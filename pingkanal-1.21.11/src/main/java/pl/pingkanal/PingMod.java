package pl.pingkanal;

import com.google.gson.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.InputUtil;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;
import java.util.*;

public class PingMod implements ClientModInitializer {
    record Ping(String nick, UUID uuid, String dim, Vec3d pos, long until) {}
    static final Map<UUID, Ping> PINGS = new HashMap<>();
    static final Net NET = new Net();
    private long lastPing;

    @Override
    public void onInitializeClient() {
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("pingkanal", "main"));
        KeyBinding ping = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.pingkanal.ping", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, cat));
        KeyBinding menu = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.pingkanal.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, cat));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (menu.wasPressed()) mc.setScreen(new ChannelScreen());
            while (ping.wasPressed()) send(mc);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> { NET.leave(); PINGS.clear(); });
        HudElementRegistry.addLast(Identifier.of("pingkanal", "pings"), (ctx, tick) -> draw(ctx));
    }

    static String server(MinecraftClient mc) {
        var s = mc.getCurrentServerEntry();
        if (s == null) return "lan";
        String a = s.address.toLowerCase(Locale.ROOT).replace(":25565", "");
        return a.startsWith("192.168.") || a.startsWith("10.") || a.startsWith("localhost") ? "lan" : a;
    }

    private void send(MinecraftClient mc) {
        if (mc.player == null || mc.world == null || System.currentTimeMillis() - lastPing < 1000) return;
        if (NET.code == null) { mc.setScreen(new ChannelScreen()); return; }
        Vec3d p = mc.player.raycast(512, 1f, false).getPos();
        lastPing = System.currentTimeMillis();
        JsonObject o = new JsonObject();
        o.addProperty("nick", mc.getSession().getUsername());
        o.addProperty("uuid", String.valueOf(mc.getSession().getUuidOrNull()));
        o.addProperty("server", server(mc));
        o.addProperty("dim", mc.world.getRegistryKey().getValue().toString());
        o.addProperty("x", p.x); o.addProperty("y", p.y); o.addProperty("z", p.z);
        NET.publish(o.toString());
    }

    static void receive(String json) {
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            if (mc.player == null || !o.get("server").getAsString().equals(server(mc))) return;
            String nick = o.get("nick").getAsString();
            if (nick.length() > 16) return;
            UUID id = UUID.fromString(o.get("uuid").getAsString());
            Vec3d pos = new Vec3d(o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble());
            if (PINGS.size() > 30) PINGS.clear();
            PINGS.put(id, new Ping(nick, id, o.get("dim").getAsString(), pos, System.currentTimeMillis() + 10_000));
            mc.player.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.6f);
        } catch (RuntimeException ignored) {}
    }

    private static void draw(DrawContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) return;
        PINGS.values().removeIf(p -> p.until() < System.currentTimeMillis());
        var cam = mc.gameRenderer.getCamera();
        double yaw = Math.toRadians(cam.getYaw()), pitch = Math.toRadians(cam.getPitch());
        Vec3d fwd = new Vec3d(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vec3d right = new Vec3d(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3d up = right.crossProduct(fwd);
        int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        double scale = h / 2.0 / Math.tan(Math.toRadians(mc.options.getFov().getValue()) / 2);
        String dim = mc.world.getRegistryKey().getValue().toString();
        for (Ping p : PINGS.values()) {
            if (!p.dim().equals(dim)) continue;
            Vec3d d = p.pos().subtract(cam.getCameraPos());
            double z = d.dotProduct(fwd), dx = d.dotProduct(right), dy = d.dotProduct(up);
            double k = z > 0.1 ? scale / z : 10000 / Math.max(1, Math.hypot(dx, dy));
            if (z <= 0.1 && Math.abs(dx) + Math.abs(dy) < 1) dy = -10;
            int x = (int) MathHelper.clamp(w / 2.0 + dx * k, 40, w - 40);
            int y = (int) MathHelper.clamp(h / 2.0 - dy * k, 20, h - 30);
            PlayerListEntry e = mc.getNetworkHandler().getPlayerListEntry(p.uuid());
            var skin = e != null ? e.getSkinTextures() : DefaultSkinHelper.getSkinTextures(p.uuid());
            ctx.fill(x - 9, y - 9, x + 9, y + 9, 0xFFFFD54A);
            PlayerSkinDrawer.draw(ctx, skin, x - 8, y - 8, 16);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, p.nick(), x, y + 11, 0xFFFFFFFF);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, (int) d.length() + "m", x, y + 21, 0xFFFFD54A);
        }
    }
}
