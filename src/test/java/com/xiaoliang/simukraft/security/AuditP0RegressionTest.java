package com.xiaoliang.simukraft.security;

import com.xiaoliang.simukraft.block.OtherControlBoxBlock;
import com.xiaoliang.simukraft.client.update.GiteeUpdateChecker;
import com.xiaoliang.simukraft.client.update.UpdateHandler;
import com.xiaoliang.simukraft.client.update.UpdateInfo;
import com.xiaoliang.simukraft.client.update.UpdateManager;
import com.xiaoliang.simukraft.entity.Gender;
import com.xiaoliang.simukraft.utils.SkinManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuditP0RegressionTest {

    @Test
    void thirdPartyAutoUpdaterAndSelfDeletingJarLogicAreDisabledByDefault() {
        assertFalse(UpdateHandler.AUTO_UPDATE_ENABLED, "Third-party auto-updater must default to disabled");
        assertFalse(UpdateManager.SELF_UPDATE_ENABLED, "Self-deleting JAR updater must default to disabled");

        GiteeUpdateChecker checker = new GiteeUpdateChecker("Kafeiqwq", "new-sim-version-hub", "1.0.0");
        assertNull(checker.checkForUpdates().join(), "Disabled checker must short-circuit without HTTP requests");

        UpdateManager manager = UpdateManager.getInstance();
        manager.reset();
        manager.setCurrentUpdate(new UpdateInfo("v9.9.9", "v9.9.9", "", "", "https://example.invalid/mod.jar", false, ""));
        assertFalse(manager.downloadUpdate().join(), "Disabled UpdateManager must refuse to download JARs");

        manager.setState(UpdateManager.UpdateState.DOWNLOAD_COMPLETE);
        assertFalse(manager.installUpdate(), "Disabled UpdateManager must refuse to move or delete JARs");
        manager.reset();
    }

    @Test
    void otherControlBoxBlockUseIsNotAnnotatedOnlyInClient() throws NoSuchMethodException {
        Method useMethod = OtherControlBoxBlock.class.getDeclaredMethod(
                "use",
                BlockState.class,
                Level.class,
                BlockPos.class,
                Player.class,
                InteractionHand.class,
                BlockHitResult.class
        );
        assertNull(useMethod.getAnnotation(OnlyIn.class),
                "OtherControlBoxBlock.use must not be @OnlyIn(Dist.CLIENT) because it overrides a server-called Block method");
    }

    @Test
    void commonNetworkPacketClassesContainZeroDirectMinecraftClientReferences() throws IOException {
        Path networkDir = Path.of("src/main/java/com/xiaoliang/simukraft/network");
        try (Stream<Path> stream = Files.list(networkDir)) {
            List<Path> offending = stream
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> {
                        try {
                            String content = Files.readString(p);
                            return content.contains("net.minecraft.client.");
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    })
                    .toList();
            assertTrue(offending.isEmpty(), "Common packet classes must not directly reference net.minecraft.client.*: " + offending);
        }
    }

    @Test
    void allNetworkManagerRegistrationsSpecifyExplicitNetworkDirection() throws IOException {
        String source = Files.readString(Path.of("src/main/java/com/xiaoliang/simukraft/network/NetworkManager.java"));
        Pattern pattern = Pattern.compile("INSTANCE\\.registerMessage\\((.*?)\\);", Pattern.DOTALL);
        Matcher matcher = pattern.matcher(source);
        int count = 0;
        while (matcher.find()) {
            count++;
            String call = matcher.group(1);
            assertTrue(
                    call.contains("NetworkDirection.PLAY_TO_CLIENT") || call.contains("NetworkDirection.PLAY_TO_SERVER"),
                    "Packet registration missing explicit NetworkDirection: " + call
            );
        }
        assertTrue(count >= 120, "Expected at least 120 packet registrations, found " + count);
    }

    @Test
    void customMaleEntity9TextureHasLowercasePngExtension() {
        ResourceLocation location = SkinManager.getTextureResourceLocation(SkinManager.getSkinPath(Gender.MALE, 9));
        assertEquals("simukraft:textures/entity/male/custom_male_entity_9.png", location.toString());

        Path lowercasePath = Path.of("src/main/resources/assets/simukraft/textures/entity/male/custom_male_entity_9.png");
        Path uppercasePath = Path.of("src/main/resources/assets/simukraft/textures/entity/male/custom_male_entity_9.PNG");
        assertTrue(Files.exists(lowercasePath), "Lowercase custom_male_entity_9.png must exist for case-sensitive filesystems/JARs");
        assertFalse(Files.exists(uppercasePath), "Uppercase custom_male_entity_9.PNG must not exist");
    }
}
