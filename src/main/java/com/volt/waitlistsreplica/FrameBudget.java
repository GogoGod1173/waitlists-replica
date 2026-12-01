mkdir -p .github/workflows gradle/wrapper src/main/resources src/main/java/com/volt/waitlistsreplica/mixin

cat << 'EOF' > gradle.properties
org.gradle.jvmargs=-Xmx2G
org.gradle.configuration-cache=false
minecraft_version=1.21.11
yarn_mappings=1.21.11+build.6
loader_version=0.19.5
loom_version=1.19.3
mod_version=1.0.0
maven_group=com.volt
archives_base_name=waitlists-replica
EOF

cat << 'EOF' > settings.gradle
pluginManagement {
    repositories {
        maven { name = 'Fabric'; url = 'https://maven.fabricmc.net/' }
        mavenCentral()
        gradlePluginPortal()
    }
}
rootProject.name = 'waitlists-replica'
EOF

cat << 'EOF' > build.gradle
plugins {
    id 'net.fabricmc.fabric-loom-remap' version "${loom_version}"
    id 'java'
}
version = project.mod_version
group = project.maven_group
base { archivesName = project.archives_base_name }
repositories { mavenCentral() }
dependencies {
    minecraft "com.mojang:minecraft:${project.minecraft_version}"
    mappings "net.fabricmc:yarn:${project.yarn_mappings}:v2"
    modImplementation "net.fabricmc:fabric-loader:${project.loader_version}"
}
processResources {
    inputs.property "version", project.version
    filesMatching("fabric.mod.json") { expand "version": project.version }
}
tasks.withType(JavaCompile).configureEach { it.options.release = 21 }
java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}
EOF

cat << 'EOF' > gradle/wrapper/gradle-wrapper.properties
distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\://services.gradle.org/distributions/gradle-8.14.2-bin.zip
networkTimeout=10000
validateDistributionUrl=true
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
EOF

cat << 'EOF' > src/main/resources/fabric.mod.json
{
  "schemaVersion": 1,
  "id": "waitlistsreplica",
  "version": "${version}",
  "name": "Waitlists FPS Replica",
  "description": "Replicates shown-frame HUD, hand, crosshair raycast, and audio listener throttling for Minecraft 1.21.11.",
  "authors": ["Volt"],
  "license": "MIT",
  "environment": "client",
  "mixins": ["waitlistsreplica.mixins.json"],
  "depends": {
    "fabricloader": ">=0.19.5",
    "minecraft": "1.21.11",
    "java": ">=21"
  }
}
EOF

cat << 'EOF' > src/main/resources/waitlistsreplica.mixins.json
{
  "required": true,
  "minVersion": "0.8",
  "package": "com.volt.waitlistsreplica.mixin",
  "compatibilityLevel": "JAVA_21",
  "client": [
    "GameRendererMixin",
    "InGameHudMixin",
    "SoundSystemMixin"
  ],
  "injectors": { "defaultRequire": 1 }
}
EOF

cat << 'EOF' > src/main/java/com/volt/waitlistsreplica/FrameBudget.java
package com.volt.waitlistsreplica;

public final class FrameBudget {
    private static final long SHOWN_FRAME_INTERVAL_NS = 16_666_666L;
    private static long lastShownTimeNs = 0L;
    private static long currentFrameTimeNs = 0L;
    private static boolean shownFrame = true;

    private FrameBudget() {}

    public static void beginFrame() {
        long now = System.nanoTime();
        currentFrameTimeNs = now;
        if (now - lastShownTimeNs >= SHOWN_FRAME_INTERVAL_NS) {
            lastShownTimeNs = now;
            shownFrame = true;
        } else {
            shownFrame = false;
        }
    }

    public static boolean isShownFrame() { return shownFrame; }
    public static long getFrameTimeNs() { return currentFrameTimeNs; }
}
EOF

cat << 'EOF' > src/main/java/com/volt/waitlistsreplica/mixin/GameRendererMixin.java
package com.volt.waitlistsreplica.mixin;

import com.volt.waitlistsreplica.FrameBudget;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void onRenderStart(CallbackInfo ci) {
        FrameBudget.beginFrame();
    }

    @Inject(method = "updateCrosshairTarget", at = @At("HEAD"), cancellable = true)
    private void skipUnseenCrosshairRaycast(float tickProgress, CallbackInfo ci) {
        if (!FrameBudget.isShownFrame()) ci.cancel();
    }

    @Inject(method = "renderHand", at = @At("HEAD"), cancellable = true)
    private void skipUnseenHand(CallbackInfo ci) {
        if (!FrameBudget.isShownFrame()) ci.cancel();
    }
}
EOF

cat << 'EOF' > src/main/java/com/volt/waitlistsreplica/mixin/InGameHudMixin.java
package com.volt.waitlistsreplica.mixin;

import com.volt.waitlistsreplica.FrameBudget;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public class InGameHudMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void skipUnseenHud(CallbackInfo ci) {
        if (!FrameBudget.isShownFrame()) ci.cancel();
    }
}
EOF

cat << 'EOF' > src/main/java/com/volt/waitlistsreplica/mixin/SoundSystemMixin.java
package com.volt.waitlistsreplica.mixin;

import com.volt.waitlistsreplica.FrameBudget;
import net.minecraft.client.sound.SoundSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundSystem.class)
public class SoundSystemMixin {
    @Inject(method = "updateListenerPosition", at = @At("HEAD"), cancellable = true)
    private void skipUnseenAudioListener(CallbackInfo ci) {
        if (!FrameBudget.isShownFrame()) ci.cancel();
    }
}
EOF

cat << 'EOF' > .github/workflows/build.yml
name: Build Fabric Mod (1.21.11)
on: [push, workflow_dispatch]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          java-version: '21'
          distribution: 'temurin'
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '8.14.2'
      - run: gradle build
      - uses: actions/upload-artifact@v4
        with:
          name: waitlists-replica-1.21.11
          path: build/libs/waitlists-replica-*.jar
EOF

git add . && git commit -m "Add Waitlists FPS replica mod" && git push
