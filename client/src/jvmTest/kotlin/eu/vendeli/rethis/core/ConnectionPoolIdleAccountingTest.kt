package eu.vendeli.rethis.core

import eu.vendeli.rethis.TestCtx
import eu.vendeli.rethis.configuration.StandaloneConfiguration
import eu.vendeli.rethis.types.common.RespVer
import io.kotest.matchers.shouldBe
import io.ktor.network.sockets.InetSocketAddress
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.time.Duration

class ConnectionPoolIdleAccountingTest : TestCtx() {
    @Test
    fun `borrowing repeatedly frees the idle slot and reuses the same connection`() = runBlocking {
        val loopback = InetAddress.getByName("127.0.0.1")
        // RESP2 without authentication or a selected database requires no server replies.
        ServerSocket(0, 1, loopback).use { server ->
            val cfg = StandaloneConfiguration(RespVer.V2).apply {
                maxConnections = 1
                pool {
                    minIdleConnections = 0
                    maxIdleConnections = 1
                    checkInterval = Duration.INFINITE
                }
            }
            val rootJob = Job()
            val factory = ConnectionFactory(cfg, rootJob)
            val pool = ConnectionPool(InetSocketAddress(loopback.hostAddress, server.localPort), cfg, factory, rootJob)
            try {
                val initial = pool.acquire()
                pool.release(initial)
                pool.haveIdleConnections() shouldBe false

                repeat(10) {
                    val borrowed = pool.acquire()
                    try {
                        (borrowed === initial) shouldBe true
                        pool.haveIdleConnections() shouldBe true
                    } finally {
                        pool.release(borrowed)
                    }
                    pool.haveIdleConnections() shouldBe false
                }
            } finally {
                pool.close()
                rootJob.cancelAndJoin()
            }
        }
    }
}
