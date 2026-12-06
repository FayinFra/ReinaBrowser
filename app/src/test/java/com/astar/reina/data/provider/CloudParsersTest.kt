package com.astar.reina.data.provider

import com.astar.reina.domain.model.CloudError
import com.astar.reina.domain.model.CloudException
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class CloudParsersTest {
    private fun expect(error: CloudError, block: () -> Unit) {
        try { block(); fail("se esperaba $error") } catch (e: CloudException) { assertEquals(error, e.error) }
    }

    @Test fun myMemoryOk() = assertEquals(
        "Hola, ¿cómo estás?",
        MyMemoryProvider.parse(200, """{"responseData":{"translatedText":"Hola, &#191;c&#243;mo est&#225;s?","match":0.99},"quotaFinished":false,"responseStatus":200}"""),
    )

    @Test fun myMemoryStatusAsString() = assertEquals(
        "Pan", MyMemoryProvider.parse(200, """{"responseData":{"translatedText":"Pan"},"responseStatus":"200"}"""),
    )

    @Test fun myMemoryQuota() = expect(CloudError.QUOTA) {
        MyMemoryProvider.parse(200, """{"responseData":{"translatedText":"MYMEMORY WARNING: YOU USED ALL AVAILABLE FREE TRANSLATIONS FOR TODAY."},"quotaFinished":true,"responseStatus":429,"responseDetails":"MYMEMORY WARNING: YOU USED ALL AVAILABLE FREE TRANSLATIONS FOR TODAY."}""")
    }

    @Test fun myMemoryBadPair() = expect(CloudError.UNSUPPORTED_LANGUAGE) {
        MyMemoryProvider.parse(200, """{"responseData":{"translatedText":"x"},"responseStatus":"403","responseDetails":"'XX' IS AN INVALID TARGET LANGUAGE . EXAMPLE: LANGPAIR=EN|IT USING 2 LETTER ISO OR RFC3066"}""")
    }

    @Test fun myMemoryGarbage() = expect(CloudError.OTHER) { MyMemoryProvider.parse(502, "<html>Bad gateway</html>") }

    @Test fun azureOk() = assertEquals(
        "¡Espera!", AzureProvider.parse(200, """[{"translations":[{"text":"¡Espera!","to":"es"}]}]"""),
    )

    @Test fun azureAuth() = expect(CloudError.AUTH) {
        AzureProvider.parse(401, """{"error":{"code":401000,"message":"The request is not authorized"}}""")
    }

    @Test fun azureQuota() = expect(CloudError.QUOTA) {
        AzureProvider.parse(403, """{"error":{"code":403001,"message":"out of call volume quota"}}""")
    }

    @Test fun googleOk() = assertEquals(
        "Hola", GoogleV2Provider.parse(200, """{"data":{"translations":[{"translatedText":"Hola"}]}}"""),
    )

    @Test fun googleBadKey() = expect(CloudError.AUTH) {
        GoogleV2Provider.parse(400, """{"error":{"code":400,"message":"API key not valid.","errors":[{"reason":"badRequest"}]}}""".replace("badRequest", "keyInvalid"))
    }

    @Test fun googleRateLimit() = expect(CloudError.QUOTA) {
        GoogleV2Provider.parse(403, """{"error":{"code":403,"errors":[{"reason":"userRateLimitExceeded"}]}}""")
    }
}
