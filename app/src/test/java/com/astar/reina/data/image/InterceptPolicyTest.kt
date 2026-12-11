package com.astar.reina.data.image

import com.astar.reina.data.image.InterceptPolicy.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterceptPolicyTest {

    @Test fun imageResponsesAreUsed() {
        assertEquals(Verdict.USE, InterceptPolicy.classify(200, "image/webp"))
        assertEquals(Verdict.USE, InterceptPolicy.classify(200, "IMAGE/JPEG; charset=binary"))
        assertEquals(Verdict.USE, InterceptPolicy.classify(206, "image/png"))
        assertEquals(Verdict.USE, InterceptPolicy.classify(200, "application/octet-stream"))
        assertEquals(Verdict.USE, InterceptPolicy.classify(200, null))
    }

    @Test fun rejectionsSendTheHostToTheWebView() {
        for (code in listOf(401, 403, 429, 503)) {
            assertEquals(Verdict.NATIVE_HOST, InterceptPolicy.classify(code, "text/html"))
        }
    }

    @Test fun challengePageInsteadOfImageSendsTheHostToTheWebView() {
        assertEquals(Verdict.NATIVE_HOST, InterceptPolicy.classify(200, "text/html; charset=UTF-8"))
        assertEquals(Verdict.NATIVE_HOST, InterceptPolicy.classify(200, "application/json"))
    }

    @Test fun otherErrorsOnlyFallBackForThatImage() {
        assertEquals(Verdict.NATIVE, InterceptPolicy.classify(404, "text/html"))
        assertEquals(Verdict.NATIVE, InterceptPolicy.classify(500, "image/png"))
        assertEquals(Verdict.NATIVE, InterceptPolicy.classify(304, null))
    }

    @Test fun rejectedHostStopsBeingIntercepted() {
        val policy = InterceptPolicy()
        assertTrue(policy.shouldIntercept("cdn.example.com"))
        assertEquals(Verdict.NATIVE, policy.judge("cdn.example.com", 404, "text/html"))
        assertTrue(policy.shouldIntercept("cdn.example.com"))
        assertEquals(Verdict.NATIVE_HOST, policy.judge("CDN.example.com", 403, "text/html"))
        assertFalse(policy.shouldIntercept("cdn.example.com"))
        assertTrue(policy.shouldIntercept("img.example.com"))
        assertFalse(policy.shouldIntercept(null))
    }

    @Test fun rememberedHostsAreBounded() {
        val policy = InterceptPolicy(maxHosts = 2)
        policy.judge("a.com", 403, null)
        policy.judge("b.com", 403, null)
        policy.judge("c.com", 403, null)
        assertTrue(policy.shouldIntercept("a.com"))
        assertFalse(policy.shouldIntercept("b.com"))
        assertFalse(policy.shouldIntercept("c.com"))
    }
}
