package com.cjcrafter.armormechanics

import com.cjcrafter.foliascheduler.ServerImplementation
import me.deecaad.core.file.FastConfiguration
import org.bukkit.Bukkit
import org.bukkit.Keyed
import org.bukkit.Registry
import org.bukkit.Server
import org.bukkit.event.Event
import org.bukkit.event.EventException
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.plugin.EventExecutor
import org.bukkit.plugin.PluginManager
import org.bukkit.plugin.RegisteredListener
import org.mockito.Answers
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

/**
 * Just enough of a server to run listeners. The events use their real [HandlerList].
 */
object TestServer {

    val pluginManager: PluginManager = mock(PluginManager::class.java)
    val server: Server = mock(Server::class.java)
    val calledEvents = ArrayList<Event>()

    init {
        `when`(server.pluginManager).thenReturn(pluginManager)
        doAnswer { calledEvents.add(it.getArgument(0)); null }.`when`(pluginManager).callEvent(anyArgument())
        doAnswer { registerEvents(it.getArgument(0), it.getArgument(1)); null }
            .`when`(pluginManager).registerEvents(anyArgument(), anyArgument())

        doReturn(mock(Registry::class.java)).`when`(server).getRegistry<Keyed>(anyArgument())

        // Bukkit#setServer needs the real server implementation
        setField(null, Bukkit::class.java, "server", server)
    }

    /** Creates a plugin with real method bodies, but without the plugin class loader. */
    fun createPlugin(): ArmorMechanics {
        val plugin = mock(ArmorMechanics::class.java, Answers.CALLS_REAL_METHODS)
        doReturn(server).`when`(plugin).server
        doReturn("ArmorMechanics").`when`(plugin).name
        doReturn(true).`when`(plugin).isEnabled
        plugin.foliaScheduler = mock(ServerImplementation::class.java, Answers.RETURNS_DEEP_STUBS)
        setField(plugin, ArmorMechanics::class.java, "armorConfigurations", FastConfiguration())
        setField(plugin, ArmorMechanics::class.java, "setConfigurations", FastConfiguration())
        setField(null, ArmorMechanics::class.java, "INSTANCE", plugin)
        return plugin
    }

    fun setField(instance: Any?, clazz: Class<*>, name: String, value: Any?) {
        val field = clazz.getDeclaredField(name)
        field.isAccessible = true
        field.set(instance, value)
    }

    private fun registerEvents(listener: Listener, plugin: org.bukkit.plugin.Plugin) {
        for (method in listener.javaClass.declaredMethods) {
            val handler = method.getAnnotation(EventHandler::class.java) ?: continue
            val eventClass = method.parameterTypes.single()
            method.isAccessible = true
            val executor = EventExecutor { target, event ->
                if (eventClass.isInstance(event)) {
                    try {
                        method.invoke(target, event)
                    } catch (ex: ReflectiveOperationException) {
                        throw EventException(ex)
                    }
                }
            }
            handlerList(eventClass).register(
                RegisteredListener(listener, executor, handler.priority, plugin, handler.ignoreCancelled)
            )
        }
    }

    private fun handlerList(eventClass: Class<*>): HandlerList {
        var clazz: Class<*>? = eventClass
        while (clazz != null) {
            val method = clazz.declaredMethods.firstOrNull { it.name == "getHandlerList" && it.parameterCount == 0 }
            if (method != null) return method.invoke(null) as HandlerList
            clazz = clazz.superclass
        }
        throw IllegalArgumentException("No handler list: $eventClass")
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> anyArgument(): T = org.mockito.ArgumentMatchers.any<T>() as T
}
