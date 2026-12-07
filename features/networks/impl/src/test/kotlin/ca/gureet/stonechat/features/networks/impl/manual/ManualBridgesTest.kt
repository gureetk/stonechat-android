/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.manual

import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.Whoami
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveredBridges
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import ca.gureet.stonechat.features.networks.impl.registry.aWhoami
import ca.gureet.stonechat.features.networks.impl.registry.mergeManualBridges
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val MANUAL_URL = "https://bridges.example.org/telegram"

@OptIn(ExperimentalCoroutinesApi::class)
class ManualBridgesTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val discovered = DiscoveredBridges()
    private val whoamiCalls = mutableListOf<String>()

    private fun TestScope.aFile() = SmallJsonFile(
        File(temporaryFolder.root, MANUAL_BRIDGES_FILE_NAME),
        ManualBridgesFileDto.serializer(),
        StandardTestDispatcher(testScheduler),
    )

    private fun TestScope.aManualBridges(serverName: String? = "example.org") = ManualBridges(aFile(), discovered, serverName)

    private fun answering(result: BridgeResult<Whoami>): suspend (String) -> BridgeResult<Whoami> = { url ->
        whoamiCalls += url
        // The address is checked with a probe (ProvisioningClient.probeWhoami); it is not allowed until it has passed.
        assertThat(discovered.contains(url)).isFalse()
        result
    }

    @Test
    fun `a bridge for the user's homeserver is added, saved and allowed`() = runTest {
        val bridges = aManualBridges()
        val result = bridges.add("$MANUAL_URL/", answering(BridgeResult.Success(aWhoami(name = "Telegram"))), isPublished = { false })
        assertThat(result).isEqualTo(AddBridgeResult.Added(MANUAL_URL, "Telegram"))
        assertThat(bridges.bridgeUrls.value).containsExactly(MANUAL_URL)
        assertThat(discovered.contains(MANUAL_URL)).isTrue()
        // A new instance reads it back from the file.
        val reloaded = ManualBridges(aFile(), DiscoveredBridges(), "example.org")
        assertThat(reloaded.urls()).containsExactly(MANUAL_URL)
    }

    @Test
    fun `a bridge for another homeserver is refused and no longer allowed`() = runTest {
        val bridges = aManualBridges()
        val result = bridges.add(MANUAL_URL, answering(BridgeResult.Success(aWhoami().copy(homeserver = "other.example.net"))), isPublished = { false })
        assertThat(result).isEqualTo(AddBridgeResult.OtherHomeserver)
        assertThat(bridges.urls()).isEmpty()
        assertThat(discovered.contains(MANUAL_URL)).isFalse()
    }

    @Test
    fun `a whoami without a homeserver is refused`() = runTest {
        val result = aManualBridges().add(MANUAL_URL, answering(BridgeResult.Success(aWhoami().copy(homeserver = null))), isPublished = { false })
        assertThat(result).isEqualTo(AddBridgeResult.OtherHomeserver)
    }

    @Test
    fun `a blank homeserver, or a user whose server name is unknown, is refused`() = runTest {
        assertThat(aManualBridges().add(MANUAL_URL, answering(BridgeResult.Success(aWhoami().copy(homeserver = " "))), isPublished = { false }))
            .isEqualTo(AddBridgeResult.OtherHomeserver)
        assertThat(aManualBridges(serverName = null).add(MANUAL_URL, answering(BridgeResult.Success(aWhoami())), isPublished = { false }))
            .isEqualTo(AddBridgeResult.OtherHomeserver)
        assertThat(discovered.contains(MANUAL_URL)).isFalse()
    }

    @Test
    fun `an add cancelled during its check leaves nothing allowed or saved`() = runTest {
        val bridges = aManualBridges()
        val job = launch {
            bridges.add(MANUAL_URL, { url ->
                whoamiCalls += url
                awaitCancellation()
            }, isPublished = { false })
        }
        runCurrent()
        assertThat(whoamiCalls).containsExactly(MANUAL_URL)
        job.cancel()
        runCurrent()
        assertThat(discovered.contains(MANUAL_URL)).isFalse()
        assertThat(bridges.urls()).isEmpty()
    }

    @Test
    fun `an address that does not answer like a bridge is not kept`() = runTest {
        val bridges = aManualBridges()
        val result = bridges.add(MANUAL_URL, answering(BridgeResult.Failure(BridgeError.MalformedAnswer)), isPublished = { false })
        assertThat(result).isEqualTo(AddBridgeResult.Failed(BridgeError.MalformedAnswer))
        assertThat(bridges.urls()).isEmpty()
        assertThat(discovered.contains(MANUAL_URL)).isFalse()
    }

    @Test
    fun `http and unsafe addresses are refused before anything is sent`() = runTest {
        val bridges = aManualBridges()
        listOf(
            "http://bridges.example.org/telegram",
            "bridges.example.org/telegram",
            "https://user:pass@bridges.example.org",
            "https://bridges.example.org/telegram?x=1",
            "https://bridges.example.org/../admin",
        ).forEach { address ->
            assertThat(bridges.add(address, answering(BridgeResult.Success(aWhoami())), isPublished = { false }))
                .isEqualTo(AddBridgeResult.InvalidAddress)
        }
        assertThat(whoamiCalls).isEmpty()
    }

    @Test
    fun `an address already published or added is not asked again`() = runTest {
        val bridges = aManualBridges()
        assertThat(bridges.add(MANUAL_URL, answering(BridgeResult.Success(aWhoami())), isPublished = { it == MANUAL_URL }))
            .isEqualTo(AddBridgeResult.AlreadyListed)
        bridges.add(MANUAL_URL, answering(BridgeResult.Success(aWhoami())), isPublished = { false })
        assertThat(bridges.add(MANUAL_URL, answering(BridgeResult.Success(aWhoami())), isPublished = { false }))
            .isEqualTo(AddBridgeResult.AlreadyListed)
        assertThat(whoamiCalls).hasSize(1)
    }

    @Test
    fun `at most ten bridges are added`() = runTest {
        val bridges = aManualBridges()
        repeat(MAX_MANUAL_BRIDGES) { n ->
            bridges.add("https://bridges.example.org/b$n", answering(BridgeResult.Success(aWhoami())), isPublished = { false })
        }
        assertThat(bridges.add(MANUAL_URL, answering(BridgeResult.Success(aWhoami())), isPublished = { false }))
            .isEqualTo(AddBridgeResult.TooMany)
    }

    @Test
    fun `removing a bridge takes away its permission`() = runTest {
        val bridges = aManualBridges()
        bridges.add(MANUAL_URL, answering(BridgeResult.Success(aWhoami())), isPublished = { false })
        bridges.remove(MANUAL_URL)
        assertThat(bridges.urls()).isEmpty()
        assertThat(discovered.contains(MANUAL_URL)).isFalse()
    }

    @Test
    fun `a saved file with http or broken entries keeps only the safe ones`() = runTest {
        File(temporaryFolder.root, MANUAL_BRIDGES_FILE_NAME).writeText(
            """{"version":1,"bridges":["http://bridges.example.org/a","$MANUAL_URL","not a url"]}"""
        )
        assertThat(aManualBridges().urls()).containsExactly(MANUAL_URL)
        assertThat(discovered.contains("http://bridges.example.org/a")).isFalse()
    }

    @Test
    fun `an unreadable file starts empty`() = runTest {
        File(temporaryFolder.root, MANUAL_BRIDGES_FILE_NAME).writeText("{not json")
        assertThat(aManualBridges().urls()).isEmpty()
    }

    @Test
    fun `the allowed list keeps only https`() {
        discovered.setManual(listOf("http://bridges.example.org/a", MANUAL_URL))
        assertThat(discovered.contains(MANUAL_URL)).isTrue()
        assertThat(discovered.contains("http://bridges.example.org/a")).isFalse()
    }

    @Test
    fun `manual bridges are merged into discovery`() {
        val manual = listOf(MANUAL_URL)
        assertThat(mergeManualBridges(DiscoveryResult.Found(listOf("https://a.example.org")), manual))
            .isEqualTo(DiscoveryResult.Found(listOf("https://a.example.org", MANUAL_URL)))
        assertThat(mergeManualBridges(DiscoveryResult.NonePublished, manual)).isEqualTo(DiscoveryResult.Found(manual))
        assertThat(mergeManualBridges(DiscoveryResult.NonePublished, emptyList())).isEqualTo(DiscoveryResult.NonePublished)
        // Offline: the registry asks the manual bridges itself, and keeps the rest as known.
        assertThat(mergeManualBridges(DiscoveryResult.CouldNotAsk, manual)).isEqualTo(DiscoveryResult.CouldNotAsk)
    }
}
