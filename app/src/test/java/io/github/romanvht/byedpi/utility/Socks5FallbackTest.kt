package io.github.romanvht.byedpi.utility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class Socks5FallbackTest {
    private val listener = "127.0.0.1" to "1080"
    private val fallback = listOf("--auto=t,s,c", "--connect-to=socks5://127.0.0.1:1081")

    @Test
    fun onlyTheActiveTcpGroupGetsTheFallbackInUiMode() {
        for (strategy in listOf(
            listOf("-Kt,h", "-o1"),
            listOf("-Kt,h", "-H:listed.example", "-o1"),
            listOf("-H:excluded.example", "-An", "-Kt,h", "-o1"),
        )) {
            for (tail in listOf(listOf("-An", "-Ku", "-a1", "-An"), listOf("-An"))) {
                val args = strategy + tail
                assertEquals(strategy + fallback + tail, args.withSocks5Fallback("127.0.0.1:1081", listener, fromUi = true))
                assertEquals(args + fallback, args.withSocks5Fallback("127.0.0.1:1081", listener))
            }
        }
    }

    @Test
    fun rejectsOwnListenerIncludingWildcardAndEquivalentIpv6() {
        val args = listOf("ciadpi", "-s1")
        for ((bind, endpoint) in listOf(
            "127.0.0.1" to "127.0.0.1:16080",
            "127.0.0.1" to "socks5://[::ffff:127.0.0.1]:16080",
            "0.0.0.0" to "127.0.0.1:16080",
            "::" to "[::1]:16080",
            "[::1]" to "[0:0:0:0:0:0:0:1]:16080",
        )) {
            val active = bind to "16080"
            assertNull(normalizeSocks5Fallback(endpoint, active))
            assertSame(args, args.withSocks5Fallback(endpoint, active))
        }
        assertEquals("socks5://192.0.2.1:1080", normalizeSocks5Fallback("192.0.2.1:1080", "0.0.0.0" to "1080"))
        assertEquals("socks5://[::1]:1080", normalizeSocks5Fallback("[::1]:1080", "0.0.0.0" to "1080"))
        assertEquals("socks5://127.0.0.1:1081", normalizeSocks5Fallback("127.0.0.1:1081", listener))
    }

    @Test
    fun manualStrategiesGetOnlyOneTrailingFallback() {
        for (strategy in listOf(
            listOf("-H:listed.example", "-s1"),
            listOf("-s1", "-At", "-r1", "-YAn", "-B2", "--auto=none", "--copy", "3"),
            listOf("-Kt", "-s1", "--auto=p=4", "-H:example.org"),
            List(15) { "-An" } + "-FB0xB",
        )) {
            val args = listOf("ciadpi") + strategy
            assertEquals(args + fallback, args.withSocks5Fallback("127.0.0.1:1081", listener))
        }
    }

    @Test
    fun incompleteOptionsCannotConsumeTheFallbackTrigger() {
        for (option in listOf("--comment", "-n", "-Fn")) {
            val args = listOf("ciadpi", "-s1", option)
            assertSame(args, args.withSocks5Fallback("127.0.0.1:1081", listener))
            val complete = args + "example.org"
            assertEquals(complete + fallback, complete.withSocks5Fallback("127.0.0.1:1081", listener))
        }
        val flags = listOf("ciadpi", "-s1", "--no-udp", "-FY")
        assertEquals(flags + fallback, flags.withSocks5Fallback("127.0.0.1:1081", listener))
    }

    @Test
    fun unfilteredFirstGroupLeavesRoomForTheFallback() {
        val args = listOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "-s1") + List(29) { "-At" }
        assertEquals(args + fallback, args.withSocks5Fallback("127.0.0.1:1081", listener))
    }

    @Test
    fun avoidsOverflowAndHonorsExplicitRoutesAtAnySize() {
        for (filter in listOf("-H:example.org", "-FKt", "--pf=443", "--ips=:192.0.2.1", "-Bi")) {
            val filtered = listOf("ciadpi", filter) + List(29) { "-At" }
            assertThrows(IllegalArgumentException::class.java) { filtered.withSocks5Fallback("127.0.0.1:1081", listener) }
        }
        val args = listOf("ciadpi") + List(30) { "-An" }
        assertThrows(IllegalArgumentException::class.java) { args.withSocks5Fallback("127.0.0.1:1081", listener) }
        val explicit = args + "-C127.0.0.2:1082"
        assertSame(explicit, explicit.withSocks5Fallback("127.0.0.1:1081", listener))
    }

    @Test
    fun normalizesNumericEndpoints() {
        assertEquals("socks5://192.0.2.1:1080", normalizeSocks5Fallback(" 192.0.2.1:1080 ", listener))
        assertEquals("socks5://[2001:db8::1]:65535", normalizeSocks5Fallback("SOCKS5://[2001:db8::1]:65535", listener))
        assertEquals("socks5://[::ffff:192.0.2.1]:1", normalizeSocks5Fallback("[::ffff:192.0.2.1]:00001", listener))
    }

    @Test
    fun rejectsInvalidOrUnsupportedEndpoints() {
        for (input in listOf(
            "proxy.example:1080", "0.0.0.0:1080", "[::]:1080", "123:1080", "192.0.2:1080",
            "192.0.002.1:1080", "192.0.2.256:1080",
            "192.0.2.1", "192.0.2.1:0", "192.0.2.1:65536", "192.0.2.1:+1080", "192.0.2.1:１０８０",
            "2001:db8::1:1080", "[2001:::1]:1080", "[fe80::1%en0]:1080", "[192.0.2.1]:1080",
            "[::ffff:192.0.002.1]:1080", "socks4://192.0.2.1:1080", "socks5://user:pass@192.0.2.1:1080",
            "socks5://192.0.2.1:1080/path", "192.0.2.1:1080 --auto=t",
        )) {
            assertNull(input, normalizeSocks5Fallback(input, listener))
        }
    }

    @Test
    fun absentOrInvalidPreferencePreservesExplicitArguments() {
        val args = listOf("ciadpi", "-s1")
        assertSame(args, args.withSocks5Fallback("  ", listener))
        assertSame(args, args.withSocks5Fallback("invalid", listener))
    }

    @Test
    fun explicitConnectOptionTakesPrecedenceOverTheSettingsFallback() {
        for (option in listOf(
            listOf("--connect-to=socks5://192.0.2.1:1080"),
            listOf("--connect-to", "socks5://192.0.2.1:1080"),
            listOf("--connect", "socks5://192.0.2.1:1080"),
            listOf("-C", "socks5://192.0.2.1:1080"),
            listOf("-FCsocks5://192.0.2.1:1080"),
        )) {
            val args = listOf("ciadpi", "-At") + option
            assertSame(args, args.withSocks5Fallback("127.0.0.1:1081", listener))
        }
    }

    @Test
    fun optionValuesAndOperandsDoNotOverrideTheSettingsFallback() {
        val args = listOf("ciadpi", "--comment", "--connect-to", "--", "-C192.0.2.1:1080")
        assertEquals(
            listOf(
                "ciadpi", "--comment", "--connect-to", "--auto=t,s,c",
                "--connect-to=socks5://127.0.0.1:1081", "--", "-C192.0.2.1:1080",
            ),
            args.withSocks5Fallback("127.0.0.1:1081", listener),
        )
    }

    @Test
    fun addsSeparateFallbackGroupBeforeOptionTerminator() {
        val args = listOf("ciadpi", "-s1", "--", "operand")
        val configured = args.withSocks5Fallback("[2001:db8::1]:1080", listener)
        assertEquals(
            listOf(
                "ciadpi", "-s1", "--auto=t,s,c",
                "--connect-to=socks5://[2001:db8::1]:1080", "--", "operand",
            ),
            configured,
        )
        assertEquals(configured.take(4), args.take(2).withSocks5Fallback("[2001:db8::1]:1080", listener))
    }

    @Test
    fun preservesExplicitTimeout() {
        for (option in listOf(
            listOf("--timeout=1"), listOf("--time", "1"), listOf("-T", "1"), listOf("-FT1"),
        )) {
            val args = listOf("ciadpi", "-s1") + option
            assertEquals(
                args + listOf("--auto=t,s,c", "--connect-to=socks5://127.0.0.1:1081"),
                args.withSocks5Fallback("127.0.0.1:1081", listener),
            )
        }
    }
}
