package com.recora.app.utils

import java.net.InetAddress
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PublicUrlGuardTest {
    @Test
    fun allowsPublicHttpAndHttpsTargets() {
        assertEquals("https://93.184.216.34/", validatePublicUrl("https://93.184.216.34").toString())
        assertEquals("http://8.8.8.8/page", validatePublicUrl("http://8.8.8.8/page").toString())
    }

    @Test
    fun rejectsLoopbackPrivateLinkLocalAndReservedAddressLiterals() {
        listOf(
            "http://127.0.0.1",
            "http://10.1.2.3",
            "http://172.20.1.2",
            "http://192.168.1.1",
            "http://169.254.169.254",
            "http://100.64.0.1",
            "http://224.0.0.1",
            "http://[::1]",
            "http://[fd00::1]",
            "http://[fe80::1]",
            "http://[2001:db8::1]"
        ).forEach { url ->
            assertThrows(UnknownHostException::class.java) { validatePublicUrl(url) }
        }
    }

    @Test
    fun rejectsHostnamesIfAnyResolvedAddressIsNotPublic() {
        val resolver: (String) -> List<InetAddress> = {
            listOf(InetAddress.getByName("93.184.216.34"), InetAddress.getByName("10.0.0.8"))
        }
        assertThrows(UnknownHostException::class.java) {
            validatePublicUrl("https://public.example", resolver)
        }
    }

    @Test
    fun revalidatesResolvedRedirectTargets() {
        val publicBase = validatePublicUrl("https://public.example", { listOf(InetAddress.getByName("93.184.216.34")) })
        val privateResolver: (String) -> List<InetAddress> = { listOf(InetAddress.getByName("127.0.0.1")) }

        assertThrows(UnknownHostException::class.java) {
            resolvePublicRedirect(publicBase, "http://127.0.0.1/admin", privateResolver)
        }
        assertEquals(
            "https://public.example/next",
            resolvePublicRedirect(publicBase, "/next", { listOf(InetAddress.getByName("93.184.216.34")) }).toString()
        )
    }

    @Test
    fun rejectsNonHttpSchemesAndEmbeddedCredentials() {
        assertThrows(IllegalArgumentException::class.java) { validatePublicUrl("file:///etc/passwd") }
        assertThrows(IllegalArgumentException::class.java) { validatePublicUrl("https://user:pass@example.com/") }
    }
}
