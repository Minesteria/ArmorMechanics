@file:Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")

package com.cjcrafter.armormechanics

import io.papermc.paper.registry.RegistryAccess
import io.papermc.paper.registry.RegistryKey
import net.bytebuddy.ByteBuddy
import net.bytebuddy.implementation.StubMethod
import net.bytebuddy.matcher.ElementMatchers
import org.bukkit.Keyed
import org.bukkit.Registry
import org.bukkit.potion.PotionEffectType
import java.lang.reflect.Proxy

/**
 * Lets classes like PotionEffectType be initialized without a server. Every value is null, except for
 * potion effect types, which have to be unique.
 */
class EmptyRegistryAccess : RegistryAccess {

    override fun <T : Keyed> getRegistry(type: Class<T>): Registry<T> = emptyRegistry(type == PotionEffectType::class.java)

    override fun <T : Keyed> getRegistry(registryKey: RegistryKey<T>): Registry<T> = emptyRegistry(registryKey == RegistryKey.MOB_EFFECT)

    @Suppress("UNCHECKED_CAST")
    private fun <T : Keyed> emptyRegistry(isPotion: Boolean): Registry<T> {
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Registry::class.java)) { _, method, _ ->
            if (isPotion && method.name in setOf("get", "getOrThrow")) createPotionType() else null
        } as Registry<T>
    }

    companion object {
        private val potionClass by lazy {
            ByteBuddy().subclass(PotionEffectType::class.java)
                .method(ElementMatchers.isAbstract()).intercept(StubMethod.INSTANCE)
                .make().load(EmptyRegistryAccess::class.java.classLoader).loaded
        }

        fun createPotionType(): PotionEffectType {
            val constructor = potionClass.getDeclaredConstructor()
            constructor.isAccessible = true
            return constructor.newInstance()
        }
    }
}
