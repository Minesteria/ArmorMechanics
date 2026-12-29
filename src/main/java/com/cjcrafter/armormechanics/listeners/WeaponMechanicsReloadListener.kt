package com.cjcrafter.armormechanics.listeners

import me.deecaad.core.events.QueueSerializerEvent
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener

/**
 * Reloads ArmorMechanics whenever WeaponMechanics reloads.
 *
 * WeaponMechanics also calls the event for its first load, so events are ignored until [armed].
 */
class WeaponMechanicsReloadListener(private val reload: () -> Unit) : Listener {

    @Volatile
    var armed = false

    @EventHandler
    fun onQueue(event: QueueSerializerEvent) {
        if (armed && "WeaponMechanics" == event.sourceName) reload()
    }
}
