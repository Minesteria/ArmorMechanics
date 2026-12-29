package com.cjcrafter.armormechanics

import com.cjcrafter.armormechanics.listeners.WeaponMechanicsReloadListener
import me.deecaad.core.events.QueueSerializerEvent
import org.bukkit.event.HandlerList
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.java.JavaPlugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.io.File

class ReloadTest {

    private lateinit var plugin: ArmorMechanics
    private lateinit var reloadListener: WeaponMechanicsReloadListener
    private var reloads = 0

    @BeforeEach
    fun setUp() {
        plugin = TestServer.createPlugin()
        reloadListener = WeaponMechanicsReloadListener { reloads++ }
        TestServer.setField(plugin, ArmorMechanics::class.java, "reloadListener", reloadListener)
        doReturn(mock(Plugin::class.java)).`when`(TestServer.pluginManager).getPlugin("WeaponMechanics")
    }

    @AfterEach
    fun tearDown() {
        HandlerList.unregisterAll(plugin)
        doReturn(null).`when`(TestServer.pluginManager).getPlugin("WeaponMechanics")
        clearInvocations(TestServer.pluginManager)
    }

    private fun listeners(): List<String> = HandlerList.getRegisteredListeners(plugin)
        .map { it.listener.javaClass.simpleName }.sorted()

    private fun queueSerializers(source: String) {
        val sourcePlugin = mock(JavaPlugin::class.java)
        `when`(sourcePlugin.name).thenReturn(source)
        val event = QueueSerializerEvent(sourcePlugin, File("."))
        for (listener in QueueSerializerEvent.getHandlerList().registeredListeners)
            listener.callEvent(event)
    }

    @Test
    fun `registering listeners again does not stack them`() {
        plugin.handleListeners().join()
        val first = listeners()
        assertTrue("WeaponMechanicsDamageListener" in first)
        assertTrue("WeaponMechanicsReloadListener" in first)

        repeat(3) { plugin.handleListeners().join() }
        assertEquals(first, listeners())
    }

    @Test
    fun `WeaponMechanics listener is only registered when it is installed`() {
        doReturn(null).`when`(TestServer.pluginManager).getPlugin("WeaponMechanics")
        plugin.handleListeners().join()
        assertTrue("WeaponMechanicsDamageListener" !in listeners())
        assertTrue("ArmorEquipListener" in listeners())
    }

    @Test
    fun `1 WeaponMechanics reload causes 1 reload`() {
        repeat(3) { plugin.handleListeners().join() }

        queueSerializers("WeaponMechanics")
        assertEquals(0, reloads, "The first load of WeaponMechanics is not a reload")

        reloadListener.armed = true
        queueSerializers("WeaponMechanics")
        assertEquals(1, reloads)

        queueSerializers("ArmorMechanics")
        assertEquals(1, reloads, "Our own configs must not cause a reload")
    }
}
