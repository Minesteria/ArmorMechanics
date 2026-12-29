package com.cjcrafter.armormechanics

import com.cjcrafter.armormechanics.listeners.ArmorEquipListener
import me.deecaad.core.events.EntityEquipmentEvent
import me.deecaad.weaponmechanics.utils.CustomTag
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.HandlerList
import org.bukkit.event.entity.EntityPotionEffectEvent
import org.bukkit.event.player.PlayerItemBreakEvent
import org.bukkit.inventory.EntityEquipment
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.potion.PotionEffect
import org.bukkit.potion.PotionEffectType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.MockedStatic
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.util.UUID

class ArmorEquipTest {

    private lateinit var tags: MockedStatic<ArmorTags>
    private lateinit var plugin: ArmorMechanics
    private lateinit var player: Player
    private lateinit var listener: ArmorEquipListener
    private lateinit var equipment: EntityEquipment

    private val nightVision = EmptyRegistryAccess.createPotionType()
    private val waterBreathing = EmptyRegistryAccess.createPotionType()
    private val worn = HashMap<EquipmentSlot, ItemStack>()
    private val titles = HashMap<ItemStack, String>()
    private val air = item(null)

    /** Every call that adds (+) or removes (-) a potion effect. */
    private val potionCalls = ArrayList<String>()

    @BeforeEach
    fun setUp() {
        TestServer.calledEvents.clear()
        plugin = TestServer.createPlugin()
        listener = ArmorEquipListener()

        tags = mockStatic(ArmorTags::class.java) {
            if (it.method.name == "getTitle") titles[it.getArgument(0)] else null
        }

        equipment = mock(EntityEquipment::class.java)
        `when`(equipment.getItem(any(EquipmentSlot::class.java))).thenAnswer { worn[it.getArgument(0)] ?: air }
        player = mock(Player::class.java)
        `when`(player.uniqueId).thenReturn(UUID.randomUUID())
        `when`(player.equipment).thenReturn(equipment)
        doAnswer { potionCalls.add("+" + name(it.getArgument<PotionEffect>(0).type)) }
            .`when`(player).addPotionEffect(any())
        doAnswer { potionCalls.add("-" + name(it.getArgument(0))); null }
            .`when`(player).removePotionEffect(any())

        plugin.armorConfigurations.set("Helmet.Bonus_Effects", bonus(nightVision))
        plugin.armorConfigurations.set("Boots.Bonus_Effects", bonus(nightVision))
        plugin.setConfigurations.set("Set", ArmorSet(bonus(waterBreathing), "Helmet", null, null, "Boots"))
    }

    @AfterEach
    fun tearDown() = tags.close()

    private fun name(type: PotionEffectType) = if (type === nightVision) "night" else "water"

    private fun bonus(type: PotionEffectType) = BonusEffect(
        listOf(PotionEffect(type, PotionEffect.INFINITE_DURATION, 0)), setOf(), null, null, null, 0.0, mapOf(), 0.0, mapOf()
    )

    private fun item(title: String?): ItemStack {
        val item = mock(ItemStack::class.java)
        `when`(item.type).thenReturn(if (title == null) Material.AIR else Material.STONE)
        `when`(item.isEmpty).thenReturn(title == null)
        `when`(item.hasItemMeta()).thenReturn(title != null)
        if (title != null) titles[item] = title
        return item
    }

    /** Changes the slot like MechanicsCore does, which changes the slot before it calls the event. */
    private fun wear(slot: EquipmentSlot, title: String?): List<String> {
        val old = worn[slot] ?: air
        val new = item(title)
        worn[slot] = new
        return call(slot, old, new)
    }

    private fun call(slot: EquipmentSlot, old: ItemStack, new: ItemStack): List<String> {
        potionCalls.clear()
        listener.onEquip(EntityEquipmentEvent(player, slot, old, new))
        return potionCalls.toList()
    }

    @Test
    fun `set bonus is applied with the last piece, and removed with the first`() {
        assertEquals(listOf("+night"), wear(EquipmentSlot.HEAD, "Helmet"))
        assertEquals(listOf("+night", "+water"), wear(EquipmentSlot.FEET, "Boots"))

        // The boots still grant night vision
        assertEquals(listOf("-night", "-water", "+night"), wear(EquipmentSlot.HEAD, null))
        assertEquals(listOf("-night"), wear(EquipmentSlot.FEET, null))
    }

    @Test
    fun `armor in a slot the set does not use neither repeats nor removes the bonus`() {
        wear(EquipmentSlot.HEAD, "Helmet")
        wear(EquipmentSlot.FEET, "Boots")
        assertEquals(listOf<String>(), wear(EquipmentSlot.CHEST, "Other"))
        assertEquals(listOf<String>(), wear(EquipmentSlot.CHEST, null))
    }

    @Test
    fun `joining with a full set applies the set bonus once`() {
        worn[EquipmentSlot.HEAD] = item("Helmet")
        worn[EquipmentSlot.FEET] = item("Boots")
        val calls = call(EquipmentSlot.FEET, air, worn[EquipmentSlot.FEET]!!) +
            call(EquipmentSlot.HEAD, air, worn[EquipmentSlot.HEAD]!!)
        assertEquals(1, calls.count { it == "+water" })
    }

    @Test
    fun `swapping a set piece for itself keeps the bonus`() {
        wear(EquipmentSlot.HEAD, "Helmet")
        wear(EquipmentSlot.FEET, "Boots")
        assertEquals("+water", wear(EquipmentSlot.FEET, "Boots").last { it.endsWith("water") })
    }

    private fun clearEffects(cancelled: Boolean) {
        val event = EntityPotionEffectEvent(
            player, PotionEffect(waterBreathing, PotionEffect.INFINITE_DURATION, 0), null, null,
            EntityPotionEffectEvent.Cause.DEATH, EntityPotionEffectEvent.Action.CLEARED, true
        )
        event.isCancelled = cancelled
        TestServer.pluginManager.registerEvents(listener, plugin)
        try {
            for (registered in EntityPotionEffectEvent.getHandlerList().registeredListeners)
                registered.callEvent(event)
        } finally {
            HandlerList.unregisterAll(plugin)
        }
    }

    @Test
    fun `set bonus is applied once more after death cleared the effects`() {
        wear(EquipmentSlot.HEAD, "Helmet")
        wear(EquipmentSlot.FEET, "Boots")

        clearEffects(cancelled = true)
        assertEquals(listOf<String>(), wear(EquipmentSlot.CHEST, "Other"))

        clearEffects(cancelled = false)
        assertEquals(listOf("+water"), wear(EquipmentSlot.CHEST, "Other"))
        assertEquals(listOf<String>(), wear(EquipmentSlot.LEGS, "Other"))
    }

    @Test
    fun `breaking armor makes MechanicsCore see the empty slot`() {
        val helmet = item("Helmet")
        worn[EquipmentSlot.FEET] = item("Boots")
        val scheduler = plugin.foliaScheduler.entity(player)

        listener.onBreak(PlayerItemBreakEvent(player, helmet))
        val task = ArgumentCaptor.forClass(Runnable::class.java)
        verify(scheduler).runDelayed(task.capture(), anyLong())
        task.value.run()

        verify(equipment).setItem(EquipmentSlot.HEAD, null)
        verify(equipment, never()).setItem(EquipmentSlot.FEET, null)
    }

    @Test
    fun `hand and animal slots are ignored`() {
        assertEquals(listOf<String>(), wear(EquipmentSlot.HAND, "Helmet"))
        assertEquals(listOf<String>(), wear(EquipmentSlot.BODY, "Helmet"))
    }

    @Test
    fun `tags are the same as in WeaponMechanics`() {
        assertEquals(CustomTag.ARMOR_TITLE.key, "${ArmorTags.NAMESPACE}:${ArmorTags.ARMOR_TITLE}")
        assertEquals(CustomTag.PREVENT_REMOVE.key, "${ArmorTags.NAMESPACE}:${ArmorTags.PREVENT_REMOVE}")
    }
}
