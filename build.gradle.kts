import io.izzel.taboolib.gradle.*
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    java
    id("io.izzel.taboolib") version "2.0.31"
    id("org.jetbrains.kotlin.jvm") version "2.3.10"
}

taboolib {
    env {
        install(Basic)
        install(BukkitFakeOp)
        install(BukkitNMSDataSerializer)
        install(BukkitNMSEntityAI)
        install(BukkitNMSItemTag)
        install(BukkitNMSUtil)
        install(BukkitNavigation)
        install(BukkitUI)
        install(BukkitUtil)
        install(CommandHelper)
        install(Bukkit)
        install(BukkitNMS)
    }
    description {
        name = "Verilog"
        contributors {
        }
    }
    version { taboolib = "6.2.4-99fb800" }
}

repositories {
    mavenCentral()
}

dependencies {
    compileOnly("ink.ptms.core:v12004:12004:mapped")
    compileOnly("ink.ptms.core:v12004:12004:universal")
    taboo(kotlin("stdlib"))
    compileOnly(fileTree("libs"))
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

tasks.withType<KotlinCompile> {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
        freeCompilerArgs.add("-Xjvm-default=all")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}