package com.cjcrafter.armormechanics

import com.cjcrafter.armormechanics.events.ResistBulletDamageEvent
import com.cjcrafter.armormechanics.listeners.WeaponMechanicsDamageListener
import me.deecaad.core.file.BukkitConfig
import me.deecaad.core.file.SerializeData
import me.deecaad.weaponmechanics.weapon.damage.ExplosionDamageSource
import me.deecaad.weaponmechanics.weapon.damage.ProjectileDamageSource
import me.deecaad.weaponmechanics.weapon.damage.WeaponDamageSource
import me.deecaad.weaponmechanics.weapon.weaponevents.WeaponDamageEntityEvent
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.LivingEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.io.File

class ResistanceTest {

    private val helmet = effect(bullet = 0.1, explosion = 0.3)
    private val chestplate = effect(
        bullet = 0.2, bulletPerWeapon = mapOf("AK_47" to 0.5),
        explosion = 0.4, explosionPerWeapon = mapOf("Grenade" to 0.0)
    )

    @BeforeEach
    fun setUp() {
        TestServer.calledEvents.clear()
    }

    private fun effect(
        bullet: Double = 0.0,
        bulletPerWeapon: Map<String, Double> = mapOf(),
        explosion: Double = 0.0,
        explosionPerWeapon: Map<String, Double> = mapOf()
    ) = BonusEffect(listOf(), setOf(), null, null, null, bullet, bulletPerWeapon, explosion, explosionPerWeapon)

    /** Returns the damage after resistance, for a weapon that deals 10 damage. */
    private fun damage(source: Class<out WeaponDamageSource>, weapon: String, vararg effects: BonusEffect): Double {
        val event = mock(WeaponDamageEntityEvent::class.java)
        `when`(event.finalDamage).thenReturn(10.0)
        `when`(event.victim).thenReturn(mock(LivingEntity::class.java))
        `when`(event.weaponTitle).thenReturn(weapon)
        val damageSource = mock(source)
        `when`(event.source).thenReturn(damageSource)

        WeaponMechanicsDamageListener { effects.toList() }.onDamage(event)

        val captor = ArgumentCaptor.forClass(Double::class.javaPrimitiveType)
        verify(event, times(1)).finalDamage = captor.capture()
        assertEquals(1, TestServer.calledEvents.filterIsInstance<ResistBulletDamageEvent>().size)
        return captor.value
    }

    @Test
    fun `bullets apply only bullet resistance, once per effect`() {
        assertEquals(7.0, damage(ProjectileDamageSource::class.java, "Pistol", helmet, chestplate), 1e-9)
    }

    @Test
    fun `per weapon resistance replaces the base resistance`() {
        assertEquals(4.0, damage(ProjectileDamageSource::class.java, "AK_47", helmet, chestplate), 1e-9)
    }

    @Test
    fun `explosions apply only explosion resistance, once per effect`() {
        assertEquals(3.0, damage(ExplosionDamageSource::class.java, "C4", helmet, chestplate), 1e-9)
    }

    @Test
    fun `per weapon explosion resistance may be 0`() {
        assertEquals(7.0, damage(ExplosionDamageSource::class.java, "Grenade", helmet, chestplate), 1e-9)
    }

    @Test
    fun `no armor does not change damage`() {
        assertEquals(10.0, damage(ProjectileDamageSource::class.java, "Pistol"), 1e-9)
    }

    @Test
    fun `other plugins can change the rate`() {
        doAnswer {
            val event = it.getArgument<Any>(0) as ResistBulletDamageEvent
            TestServer.calledEvents.add(event)
            event.rate = 0.25
            null
        }.doAnswer { null }.`when`(TestServer.pluginManager).callEvent(TestServer.anyArgument())
        try {
            assertEquals(2.5, damage(ProjectileDamageSource::class.java, "Pistol", helmet), 1e-9)
        } finally {
            doAnswer { TestServer.calledEvents.add(it.getArgument(0)); null }
                .`when`(TestServer.pluginManager).callEvent(TestServer.anyArgument())
        }
    }

    @Test
    fun `bullet and explosion per weapon lists are read separately`() {
        val yaml = YamlConfiguration()
        yaml.loadFromString(
            """
            Bonus_Effects:
              Bullet_Resistance:
                Base: 0.1
                Per_Weapon:
                  - AK_47 0.5
              Explosion_Resistance:
                Base: 0.2
                Per_Weapon:
                  - Grenade 0.6
                  - C4 0.7
            """.trimIndent()
        )
        val bonus = BonusEffect().serialize(SerializeData(File("Armor.yml"), "Bonus_Effects", BukkitConfig(yaml)))

        assertEquals(mapOf("AK_47" to 0.5), bonus.perWeaponBulletResistances)
        assertEquals(mapOf("Grenade" to 0.6, "C4" to 0.7), bonus.perWeaponExplosionResistances)
        assertEquals(0.1, bonus.getBulletResistance("Grenade"))
        assertEquals(0.2, bonus.getExplosionResistance("AK_47"))
    }
}
