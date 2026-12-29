import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jreleaser.model.Active
import xyz.jpenilla.resourcefactory.bukkit.Permission
import xyz.jpenilla.resourcefactory.paper.PaperPluginYaml

group = "com.cjcrafter"
version = "4.2.0"

plugins {
    `java-library`
    kotlin("jvm") version "2.3.21"
    id("com.gradleup.shadow") version "9.4.2"
    id("xyz.jpenilla.resource-factory-paper-convention") version "1.3.1"
    `maven-publish`
    id("org.jreleaser") version "1.27.0"
}

// Local integration builds: "-PmechanicsLocalRepo=<dir>" resolves the other Mechanics plugins from that
// file repository only, and adds it as the "mechanicsLocal" publishing target.
val mechanicsLocalRepo = providers.gradleProperty("mechanicsLocalRepo").orNull
if (mechanicsLocalRepo == null) {
    logger.warn("mechanicsLocalRepo is not set: using the published MechanicsCore and WeaponMechanics. This is not the Paper 26.3 integration build.")
}

fun providerVersion(property: String, published: Provider<String>): String {
    return providers.gradleProperty(property).orNull
        ?: if (mechanicsLocalRepo == null) published.get()
        else throw GradleException("mechanicsLocalRepo is set, so -P$property=<version> is required")
}

val mechanicsCore = "com.cjcrafter:mechanicscore:" + providerVersion("mechanicsCoreVersion", libs.versions.mechanicsCore)
val weaponMechanics = "com.cjcrafter:weaponmechanics:" + providerVersion("weaponMechanicsVersion", libs.versions.weaponMechanics)

paperPluginYaml {
    main = "com.cjcrafter.armormechanics.ArmorMechanics"
    apiVersion = "26.3"
    foliaSupported = true

    authors = listOf("CJCrafter")
    dependencies {
        server("MechanicsCore", required = true, load = PaperPluginYaml.Load.BEFORE)
        server("WeaponMechanics", required = false, load = PaperPluginYaml.Load.BEFORE)
        // Paper plugins can only see the classes of plugins that are listed here
        server("MythicMobs", required = false, load = PaperPluginYaml.Load.BEFORE)
    }

    permissions {
        register("armormechanics.preventremovebypass") {
            description = "Allow users to remove armor which normally can't be removed"
            default = Permission.Default.OP
        }
    }
}

repositories {
    if (mechanicsLocalRepo != null) {
        // Exclusive, so a missing provider fails the build instead of falling back to a public copy
        exclusiveContent {
            forRepository {
                maven {
                    name = "mechanicsLocal"
                    url = file(mechanicsLocalRepo).toURI()
                }
            }
            filter {
                includeModule("com.cjcrafter", "mechanicscore")
                includeModule("com.cjcrafter", "weaponmechanics")
                includeModule("com.cjcrafter", "armormechanics")
            }
        }
    }
    mavenCentral()
    maven(url = "https://repo.papermc.io/repository/maven-public/") // Paper
    maven(url = "https://mvn.lumine.io/repository/maven-public/") // MythicMobs
}

dependencies {
    // Core Minecraft dependencies
    compileOnly(libs.paper)
    compileOnly(mechanicsCore)
    compileOnly(weaponMechanics)

    // External "hooks" or plugins that we might interact with
    compileOnly(libs.mythicMobs)

    // Provided (shaded and relocated) by MechanicsCore at runtime
    compileOnly(libs.bstats)
    compileOnly(libs.commandApi)
    compileOnly(libs.commandApiKotlin)
    compileOnly(libs.foliaScheduler)

    testImplementation(libs.paper)
    testImplementation(mechanicsCore)
    testImplementation(weaponMechanics)
    testImplementation(libs.bstats)
    testImplementation(libs.commandApi)
    testImplementation(libs.commandApiKotlin)
    testImplementation(libs.foliaScheduler)
    testImplementation(platform(libs.junitBom))
    testImplementation(libs.junitJupiter)
    testImplementation(libs.mockito)
    testRuntimeOnly(libs.junitPlatformLauncher)
}

// The plain JAR has the same file name as the shadow JAR. Keep it (the published artifact) in its own
// directory, so that the two tasks never overwrite each other's output.
tasks.jar {
    destinationDirectory.set(layout.buildDirectory.dir("unshaded"))
}

tasks.shadowJar {
    archiveFileName.set("ArmorMechanics-${project.version}.jar")

    // Everything we use (including the kotlin-stdlib that the kotlin plugin adds) is provided by
    // MechanicsCore, so no dependency is bundled. References are still relocated to Core's copies.
    configurations.set(emptyList())
    exclude("META-INF/*.kotlin_module")

    val libPackage = "me.deecaad.core.lib"

    relocate("org.bstats", "$libPackage.bstats")
    relocate("dev.jorel.commandapi", "$libPackage.commandapi")
    relocate("com.cjcrafter.foliascheduler", "$libPackage.scheduler")
    relocate("kotlin.", "$libPackage.kotlin.")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

tasks {
    compileJava {
        options.encoding = Charsets.UTF_8.name() // We want UTF-8 for everything
        options.release.set(25)
    }
    javadoc {
        options.encoding = Charsets.UTF_8.name() // We want UTF-8 for everything
    }
    processResources {
        filteringCharset = Charsets.UTF_8.name() // We want UTF-8 for everything
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
    }
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("failed", "skipped", "passed")
        exceptionFormat = TestExceptionFormat.FULL
    }

    // PackagedJarTest inspects the JAR that server owners install
    val shadowJarFile = tasks.shadowJar.flatMap { it.archiveFile }
    inputs.file(shadowJarFile).withPropertyName("shadowJar").withPathSensitivity(PathSensitivity.NONE)
    doFirst { systemProperty("armormechanics.shadowJar", shadowJarFile.get().asFile.absolutePath) }
}

// Only the unshaded java component is published
shadow {
    addShadowVariantIntoJavaComponent.set(false)
}

val sourcesJar by tasks.registering(Jar::class) {
    archiveClassifier.set("sources")
    from(sourceSets.main.get().allSource)
}

val javadocJar by tasks.registering(Jar::class) {
    archiveClassifier.set("javadoc")
    from(tasks.named("javadoc").map { it.outputs.files })
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            artifact(sourcesJar)
            artifact(javadocJar)

            groupId = "com.cjcrafter"
            artifactId = "armormechanics"
            version = providers.gradleProperty("mechanicsPublishVersion").getOrElse(project.version.toString())

            pom {
                name.set("ArmorMechanics")
                description.set("Lightweight custom armor Bukkit plugin ")
                url.set("https://github.com/WeaponMechanics/ArmorMechanics")

                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://opensource.org/licenses/MIT")
                    }
                }
                developers {
                    developer {
                        id.set("CJCrafter")
                        name.set("Collin Barber")
                        email.set("collinjbarber@gmail.com")
                    }
                    developer {
                        id.set("DeeCaaD")
                        name.set("DeeCaaD")
                        email.set("perttu.kangas@hotmail.fi")
                    }
                }
                scm {
                    connection.set("scm:git:git://github.com/WeaponMechanics/ArmorMechanics.git")
                    developerConnection.set("scm:git:ssh://github.com/WeaponMechanics/ArmorMechanics.git")
                    url.set("https://github.com/WeaponMechanics/ArmorMechanics")
                }
            }
        }
    }

    // Deploy this repository locally for staging, then let the root project actually
    // upload the maven repo using jReleaser
    repositories {
        maven {
            name = "stagingDeploy"
            url = layout.buildDirectory.dir("staging-deploy").map { it.asFile.toURI() }.get()
        }
        if (mechanicsLocalRepo != null) {
            maven {
                name = "mechanicsLocal"
                url = file(mechanicsLocalRepo).toURI()
            }
        }
    }
}

jreleaser {
    gitRootSearch.set(true)

    project {
        name.set("ArmorMechanics")
        group = "com.cjcrafter"
        version = findProperty("version").toString()
        description = "Lightweight custom armor Bukkit plugin "
        authors.add("CJCrafter <collinjbarber@gmail.com>")
        authors.add("DeeCaaD <perttu.kangas@hotmail.fi>")
        license = "MIT" // SPDX identifier
        copyright = "Copyright © 2023-2025 CJCrafter, DeeCaaD"

        links {
            homepage.set("https://github.com/WeaponMechanics/ArmorMechanics")
            documentation.set("https://github.com/WeaponMechanics/ArmorMechanics#readme")
        }

        java {
            groupId = "com.cjcrafter"
            artifactId = "armormechanics"
            version = findProperty("version").toString()
        }

        snapshot {
            fullChangelog.set(true)
        }
    }

    signing {
        active.set(Active.ALWAYS)
        armored.set(true)
    }

    deploy {
        maven {
            mavenCentral {
                create("releaseDeploy") {
                    active.set(Active.RELEASE)
                    url.set("https://central.sonatype.com/api/v1/publisher")
                    // run ./gradlew publish before deployment
                    stagingRepository("build/staging-deploy")
                    // Credentials (JRELEASER_MAVENCENTRAL_USERNAME, JRELEASER_MAVENCENTRAL_PASSWORD or JRELEASER_MAVENCENTRAL_TOKEN)
                    // will be picked up from ~/.jreleaser/config.toml
                    maxRetries = 200
                }
            }

            nexus2 {
                create("sonatypeSnapshots") {
                    active.set(Active.SNAPSHOT)
                    url.set("https://central.sonatype.com/repository/maven-snapshots/")
                    snapshotUrl.set("https://central.sonatype.com/repository/maven-snapshots/")
                    applyMavenCentralRules = true
                    snapshotSupported = true
                    closeRepository = true
                    releaseRepository = true
                    stagingRepository("build/staging-deploy")
                }
            }
        }
    }

    distributions {
        create("armormechanics") {
            active.set(Active.ALWAYS)
            distributionType.set(org.jreleaser.model.Distribution.DistributionType.SINGLE_JAR)
            artifact {
                path.set(file("build/libs/ArmorMechanics-${findProperty("version")}.jar"))
            }
        }
    }

    release {
        github {
            repoOwner.set("WeaponMechanics")
            name.set("ArmorMechanics")
            host.set("github.com")

            val version = findProperty("version").toString()
            val isSnapshot = version.endsWith("-SNAPSHOT")
            releaseName.set(if (isSnapshot) "SNAPSHOT" else "v$version")
            tagName.set("v{{projectVersion}}")
            draft.set(false)
            skipTag.set(isSnapshot)
            overwrite.set(false)
            update { enabled.set(isSnapshot) }

            prerelease {
                enabled.set(isSnapshot)
                pattern.set(".*-SNAPSHOT")
            }

            commitAuthor {
                name.set("Collin Barber")
                email.set("collinjbarber@gmail.com")
            }

            changelog {
                formatted.set(Active.ALWAYS)
                preset.set("conventional-commits")
                format.set("- {{commitShortHash}} {{commitTitle}}")
                contributors {
                    enabled.set(true)
                    format.set("{{contributorUsernameAsLink}}")
                }
                hide {
                    contributors.set(listOf("[bot]"))
                }
            }
        }
    }
}
