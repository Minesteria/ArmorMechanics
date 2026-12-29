package com.cjcrafter.armormechanics.listeners

import com.cjcrafter.armormechanics.ArmorMechanics
import com.cjcrafter.armormechanics.ArmorMechanicsAPI
import com.cjcrafter.armormechanics.ArmorSet
import com.cjcrafter.armormechanics.BonusEffect
import com.cjcrafter.armormechanics.events.ArmorMechanicsDequipEvent
import com.cjcrafter.armormechanics.events.ArmorMechanicsEquipEvent
import me.deecaad.core.events.EntityEquipmentEvent
import me.deecaad.core.mechanics.CastData
import org.bukkit.Bukkit
import org.bukkit.entity.LivingEntity
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityPotionEffectEvent
import org.bukkit.event.player.PlayerItemBreakEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.EntityEquipment
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.potion.PotionEffect
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class ArmorEquipListener : Listener {

    /**
     * The set bonus that was last applied to each player. When a player joins, there is 1 equip event
     * per armor slot while the whole set is already worn, but the bonus should only be applied once.
     */
    private val activeSets = ConcurrentHashMap<UUID, ArmorSet>()

    @EventHandler
    fun onEquip(event: EntityEquipmentEvent) {
        if (event.slot !in ARMOR_SLOTS) return
        if (event.isDequipping) dequip(event)
        if (event.isEquipping) equip(event)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        activeSets.remove(event.player.uniqueId)
    }

    /**
     * When all effects are cleared (respawn, totem, milk), the armor is still worn but the effects of the
     * set bonus are gone, so the next equip event has to apply it again. This is not called for a
     * cancelled death, and dequipping removes effects 1 by 1.
     */
    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    fun onClearEffects(event: EntityPotionEffectEvent) {
        if (event.action == EntityPotionEffectEvent.Action.CLEARED) activeSets.remove(event.entity.uniqueId)
    }

    /**
     * When vanilla breaks an item, the stack is emptied in place, so MechanicsCore cannot see that the
     * slot changed. Writing the empty slot back makes it call the missing [EntityEquipmentEvent].
     */
    @EventHandler
    fun onBreak(event: PlayerItemBreakEvent) {
        if (ArmorMechanicsAPI.getArmorTitle(event.brokenItem) == null) return

        val player = event.player
        ArmorMechanics.getInstance().foliaScheduler.entity(player).runDelayed(Runnable {
            val equipment = player.equipment
            for (slot in ARMOR_SLOTS) {
                if (equipment.getItem(slot).isEmpty) equipment.setItem(slot, null)
            }
        }, 1L)
    }

    fun equip(event: EntityEquipmentEvent) {
        val entity = event.entity as LivingEntity
        val item = event.equipped
        val title = ArmorMechanicsAPI.getArmorTitle(item)

        // When the equipped armor is not from ArmorMechanics, skip
        if (title.isNullOrEmpty()) return
        val bonus = getBonus(title)

        val equipEvent = ArmorMechanicsEquipEvent(entity, item, title, bonus?.equipMechanics, ArrayList(bonus?.potions ?: listOf()))
        Bukkit.getPluginManager().callEvent(equipEvent)
        equipEvent.equipMechanics?.use(CastData(entity, title, item))
        for (potion in equipEvent.potions)
            entity.addPotionEffect(potion)

        // Determine which set they will be wearing after the armor is equipped
        val set = getSet(entity.equipment!!, event.slot, title) ?: return
        if (activeSets.put(entity.uniqueId, set) === set) return

        set.bonus.equipMechanics?.use(CastData(entity, title, item))
        for (potion in set.bonus.potions)
            entity.addPotionEffect(potion)
    }

    fun dequip(event: EntityEquipmentEvent) {
        val entity = event.entity as LivingEntity
        val item = event.dequipped
        val title = ArmorMechanicsAPI.getArmorTitle(item)

        // When the equipped armor is not from ArmorMechanics, skip
        if (title.isNullOrEmpty()) return
        val bonus = getBonus(title)

        val dequipEvent = ArmorMechanicsDequipEvent(entity, item, title, bonus?.dequipMechanics, bonus?.potions?.toMutableList() ?: mutableListOf())
        Bukkit.getPluginManager().callEvent(dequipEvent)

        dequipEvent.dequipMechanics?.use(CastData(entity, title, item))
        val removed = ArrayList<PotionEffect>(dequipEvent.potions)

        // Set bonus is a little weird, as we need to check if the user
        // previously had a set bonus, and if it needs to be removed.
        // This code is done weirdly (by setting the changed armor both
        // for old set and new set), since the event may be called either
        // before or after the entity's equipment is changed
        val equipment = entity.equipment!!
        val oldSet = getSet(equipment, event.slot, title)
        val newSet = getSet(equipment, event.slot, null)
        if (oldSet != null && oldSet !== newSet) {
            oldSet.bonus.dequipMechanics?.use(CastData(entity, title, item))
            removed.addAll(oldSet.bonus.potions)

            if (newSet == null) activeSets.remove(entity.uniqueId)
            else activeSets[entity.uniqueId] = newSet
        }

        if (removed.isEmpty()) return
        for (potion in removed)
            entity.removePotionEffect(potion.type)

        // The armor that is still worn may grant the same potion effects
        val remaining = ARMOR_SLOTS.filter { it != event.slot }
            .mapNotNull { slot -> ArmorMechanicsAPI.getArmorTitle(equipment.getItem(slot))?.let(::getBonus) }
            .plus(listOfNotNull(newSet?.bonus))
        for (potion in remaining.flatMap { it.potions }) {
            if (removed.any { it.type == potion.type }) entity.addPotionEffect(potion)
        }
    }

    private fun getBonus(title: String): BonusEffect? {
        return ArmorMechanics.getInstance().armorConfigurations.get<BonusEffect>("$title.Bonus_Effects")
    }

    /**
     * Returns the set worn by the entity, as if [title] was the armor in the given [slot].
     */
    private fun getSet(equipment: EntityEquipment, slot: EquipmentSlot, title: String?): ArmorSet? {
        val (helmet, chestplate, leggings, boots) = ARMOR_SLOTS.map {
            if (it == slot) title else ArmorMechanicsAPI.getArmorTitle(equipment.getItem(it))
        }
        return ArmorMechanicsAPI.getSet(helmet, chestplate, leggings, boots)
    }

    companion object {
        private val ARMOR_SLOTS = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)
    }
}
