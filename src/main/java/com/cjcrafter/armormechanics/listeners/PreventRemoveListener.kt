package com.cjcrafter.armormechanics.listeners

import com.cjcrafter.armormechanics.ArmorTags
import io.papermc.paper.event.player.PlayerSwapWithEquipmentSlotEvent
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryType

class PreventRemoveListener : Listener {

    @EventHandler(ignoreCancelled = true)
    fun onClick(event: InventoryClickEvent) {
        if (event.slotType != InventoryType.SlotType.ARMOR) return
        if (event.whoClicked.hasPermission(BYPASS_PERMISSION)) return
        val item = event.clickedInventory?.getItem(event.slot)
        if (ArmorTags.isPreventRemove(item)) event.isCancelled = true
    }

    /**
     * Right-clicking with armor in hand swaps it with the worn armor, without any inventory click.
     */
    @EventHandler(ignoreCancelled = true)
    fun onSwap(event: PlayerSwapWithEquipmentSlotEvent) {
        if (event.player.hasPermission(BYPASS_PERMISSION)) return
        if (ArmorTags.isPreventRemove(event.itemToSwap)) event.isCancelled = true
    }

    companion object {
        const val BYPASS_PERMISSION = "armormechanics.preventremovebypass"
    }
}
