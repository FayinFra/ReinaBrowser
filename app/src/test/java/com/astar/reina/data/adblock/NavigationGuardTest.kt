package com.astar.reina.data.adblock

import com.astar.reina.data.adblock.NavigationGuard.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationGuardTest {
    private var now = 1_000_000L
    private val list = DomainBlocklist.parse(sequenceOf("adnetwork.com"))
    private val guard = NavigationGuard({ list }, { now })

    private fun decide(
        current: String?,
        target: String,
        gesture: Boolean = false,
        redirect: Boolean = false,
        link: Boolean = false,
    ) = guard.decide(current, target, gesture, redirect, link)

    @Test fun blocklistedTargetIsBlockedEvenWithTap() {
        assertEquals(Verdict.BLOCK_AD, decide("https://site.com/a", "https://go.adnetwork.com/x", gesture = true, link = true))
        assertEquals(Verdict.BLOCK_AD, decide("https://site.com/a", "https://adnetwork.com/x", redirect = true))
    }

    @Test fun sameSiteIsAlwaysAllowed() {
        now += 60_000
        assertEquals(Verdict.ALLOW, decide("https://www.site.com/a", "https://m.site.com/b"))
        assertEquals(Verdict.ALLOW, decide("https://a.site.co.uk/", "https://b.site.co.uk/"))
    }

    @Test fun differentSitesUnderPublicSuffixAreDifferent() {
        now += 60_000
        assertEquals(Verdict.BLOCK_REDIRECT, decide("https://one.co.uk/", "https://two.co.uk/"))
    }

    @Test fun firstPageAndServerRedirectsAllowed() {
        now += 60_000
        assertEquals(Verdict.ALLOW, decide(null, "https://other.com/"))
        now += 60_000
        assertEquals(Verdict.ALLOW, decide("https://site.com/", "https://other.com/", redirect = true))
    }

    @Test fun tapOnLinkAllowed() {
        now += 60_000
        assertEquals(Verdict.ALLOW, decide("https://site.com/", "https://other.com/", gesture = true, link = true))
    }

    @Test fun tapOutsideLinkThatChangesSiteIsBlocked() {
        now += 60_000
        assertEquals(Verdict.BLOCK_REDIRECT, decide("https://site.com/", "https://unknown-ad.xyz/", gesture = true))
    }

    @Test fun automaticHopShortlyAfterAllowedNavigationIsAllowed() {
        guard.noteUserNavigation()
        now += 1_500
        assertEquals(Verdict.ALLOW, decide("https://t.co/abc", "https://news.com/story"))
    }

    @Test fun automaticRedirectLaterIsBlocked() {
        guard.noteUserNavigation()
        now += NavigationGuard.CHAIN_WINDOW_MS + 1
        assertEquals(Verdict.BLOCK_REDIRECT, decide("https://site.com/", "https://other.com/"))
    }

    @Test fun nonHttpTargetIsLeftAlone() {
        assertEquals(Verdict.ALLOW, decide("https://site.com/", "not a url"))
    }
}
