package com.cjcrafter.armormechanics

import com.cjcrafter.armormechanics.listeners.PreventRemoveListener
import io.papermc.paper.event.player.PlayerSwapWithEquipmentSlotEvent
import org.bukkit.entity.Player
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

class PreventRemoveTest {

    private val worn = mock(ItemStack::class.java)

    private fun player(bypass: Boolean): Player {
        val player = mock(Player::class.java)
        `when`(player.hasPermission("armormechanics.preventremovebypass")).thenReturn(bypass)
        return player
    }

    private fun withTag(preventRemove: Boolean, block: () -> Unit) {
        mockStatic(ArmorTags::class.java) { it.method.name == "isPreventRemove" && preventRemove && it.arguments[0] === worn }
            .use { block() }
    }

    @ParameterizedTest
    @CsvSource("true, false, true", "true, true, false", "false, false, false")
    fun `right click swap`(preventRemove: Boolean, bypass: Boolean, cancelled: Boolean) = withTag(preventRemove) {
        `when`(worn.clone()).thenReturn(worn)
        val inHand = mock(ItemStack::class.java)
        `when`(inHand.clone()).thenReturn(inHand)
        val event = PlayerSwapWithEquipmentSlotEvent(player(bypass), inHand, EquipmentSlot.HEAD, worn)
        PreventRemoveListener().onSwap(event)
        assertEquals(cancelled, event.isCancelled)
    }

    @ParameterizedTest
    @CsvSource("ARMOR, false, true", "ARMOR, true, false", "CONTAINER, false, false")
    fun `inventory click`(slotType: InventoryType.SlotType, bypass: Boolean, cancelled: Boolean) = withTag(true) {
        val inventory = mock(Inventory::class.java)
        `when`(inventory.getItem(39)).thenReturn(worn)
        val clicker = player(bypass)
        val event = mock(InventoryClickEvent::class.java)
        `when`(event.slotType).thenReturn(slotType)
        `when`(event.whoClicked).thenReturn(clicker)
        `when`(event.clickedInventory).thenReturn(inventory)
        `when`(event.slot).thenReturn(39)

        PreventRemoveListener().onClick(event)
        verify(event, if (cancelled) times(1) else never()).isCancelled = true
    }
}
