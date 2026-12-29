package com.cjcrafter.armormechanics

import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.jar.JarFile

/**
 * Checks the shadow JAR, and that WeaponMechanics and MythicMobs stay optional.
 */
class PackagedJarTest {

    /** The only classes that may mention an optional plugin. They are only loaded when it is installed. */
    private val optionalClasses = setOf(
        "events/ResistBulletDamageEvent",
        "lib/MythicMobsArmorDrop",
        "listeners/MythicMobsListener",
        "listeners/WeaponMechanicsDamageListener",
    ).map { "com/cjcrafter/armormechanics/$it" }

    private val entries: Map<String, ByteArray> = JarFile(File(System.getProperty("armormechanics.shadowJar"))).use { jar ->
        jar.entries().asSequence().filter { !it.isDirectory }.associate { it.name to jar.getInputStream(it).readBytes() }
    }
    private val classes = entries.filterKeys { it.endsWith(".class") }

    private fun ByteArray.mentions(text: String) = String(this, Charsets.ISO_8859_1).contains(text)

    @Test
    fun `contains only our own classes`() {
        assertTrue(classes.isNotEmpty())
        assertEquals(setOf<String>(), classes.keys.filterNot { it.startsWith("com/cjcrafter/armormechanics/") }.toSet())
        assertEquals(setOf<String>(), entries.keys.filter { it.endsWith(".kotlin_module") || it.startsWith("META-INF/maven") }.toSet())
    }

    @Test
    fun `libraries are relocated to MechanicsCore`() {
        val lib = "me/deecaad/core/lib"
        for ((name, bytes) in classes) {
            val text = String(bytes, Charsets.ISO_8859_1)
                .replace(Regex("SMAP.*?[*]E", RegexOption.DOT_MATCHES_ALL), "") // names of inlined source files
                .replace(Regex("$lib/(kotlin|commandapi|scheduler|bstats)/"), "")
            for (original in listOf("kotlin/jvm/", "kotlin/Metadata", "dev/jorel/", "com/cjcrafter/foliascheduler", "org/bstats"))
                assertFalse(text.contains(original), "$name mentions $original")
        }
        assertTrue(classes.values.any { it.mentions("$lib/kotlin/") })
        assertTrue(classes.values.any { it.mentions("$lib/commandapi/") })
    }

    @Test
    fun `descriptor and default configs`() {
        val yaml = YamlConfiguration.loadConfiguration(entries["paper-plugin.yml"]!!.inputStream().reader())
        assertEquals("ArmorMechanics", yaml.getString("name"))
        assertEquals("com.cjcrafter.armormechanics.ArmorMechanics", yaml.getString("main"))
        assertEquals("26.3", yaml.getString("api-version"))
        assertFalse(yaml.getString("version").isNullOrBlank())
        assertEquals("op", yaml.getString("permissions/armormechanics.preventremovebypass/default".replace('/', '.'))
            ?: yaml.getConfigurationSection("permissions")!!.getValues(true)
                .entries.first { it.key.endsWith("preventremovebypass.default") }.value.toString())

        for ((dependency, required) in mapOf("MechanicsCore" to true, "WeaponMechanics" to false, "MythicMobs" to false)) {
            val section = yaml.getConfigurationSection("dependencies.server.$dependency")
            assertNotNull(section, dependency)
            assertEquals(required, section!!.getBoolean("required"), dependency)
            assertEquals("BEFORE", section.getString("load"), dependency)
        }

        for (file in listOf("config.yml", "armors/Armor.yml", "sets/Set.yml"))
            assertNotNull(entries["ArmorMechanics/$file"], file)
    }

    @Test
    fun `only the optional classes mention optional plugins`() {
        val mentioning = classes.filterValues { it.mentions("me/deecaad/weaponmechanics") || it.mentions("io/lumine/") }
            .keys.map { it.removeSuffix(".class") }.toSet()
        assertEquals(optionalClasses.toSet(), mentioning)
    }

    @Test
    fun `other classes can be reflected without the optional plugins`() {
        val loader = object : ClassLoader(javaClass.classLoader) {
            override fun loadClass(name: String, resolve: Boolean): Class<*> {
                if (name.startsWith("me.deecaad.weaponmechanics") || name.startsWith("io.lumine"))
                    throw ClassNotFoundException(name)
                if (!name.startsWith("com.cjcrafter.armormechanics")) return super.loadClass(name, resolve)

                findLoadedClass(name)?.let { return it }
                val bytes = parent.getResourceAsStream(name.replace('.', '/') + ".class")?.readBytes()
                    ?: throw ClassNotFoundException(name)
                return defineClass(name, bytes, 0, bytes.size)
            }
        }

        // Bukkit's registerEvents and the config serializers reflect these members
        for (path in classes.keys.map { it.removeSuffix(".class") } - optionalClasses.toSet()) {
            val clazz = loader.loadClass(path.replace('/', '.'))
            clazz.declaredMethods
            clazz.methods
            clazz.declaredFields
            clazz.constructors
        }
    }
}
