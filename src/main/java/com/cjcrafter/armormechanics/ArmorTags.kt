package com.cjcrafter.armormechanics

import me.deecaad.core.compatibility.CompatibilityAPI
import org.bukkit.inventory.ItemStack

/**
 * The persistent tags stored on armor items. These are the same keys as `ARMOR_TITLE` and
 * `PREVENT_REMOVE` in WeaponMechanics' `CustomTag`, but that class cannot be used here because
 * WeaponMechanics is an optional dependency.
 */
internal object ArmorTags {

    const val NAMESPACE = "armormechanics"
    const val ARMOR_TITLE = "armor-title"
    const val PREVENT_REMOVE = "prevent-remove"

    @JvmStatic
    fun getTitle(item: ItemStack): String? {
        return CompatibilityAPI.getNBTCompatibility().getString(item, NAMESPACE, ARMOR_TITLE)
    }

    @JvmStatic
    fun setTitle(item: ItemStack, title: String) {
        CompatibilityAPI.getNBTCompatibility().setString(item, NAMESPACE, ARMOR_TITLE, title)
    }

    @JvmStatic
    fun isPreventRemove(item: ItemStack?): Boolean {
        if (item == null || !item.hasItemMeta()) return false
        return CompatibilityAPI.getNBTCompatibility().getInt(item, NAMESPACE, PREVENT_REMOVE) == 1
    }

    @JvmStatic
    fun setPreventRemove(item: ItemStack) {
        CompatibilityAPI.getNBTCompatibility().setInt(item, NAMESPACE, PREVENT_REMOVE, 1)
    }
}
