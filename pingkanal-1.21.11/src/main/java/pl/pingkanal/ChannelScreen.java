package pl.pingkanal;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import java.util.*;

public class ChannelScreen extends Screen {
    private static final Deque<String> RECENT = new ArrayDeque<>();
    private TextFieldWidget field;

    public ChannelScreen() { super(Text.literal("Kanały pingów")); }

    @Override
    protected void init() {
        int x = width / 2 - 100, y = height / 4;
        field = new TextFieldWidget(textRenderer, x, y + 20, 200, 20, Text.literal("kod"));
        field.setMaxLength(4);
        addDrawableChild(field);
        button("Dołącz", x, y + 45, 98, () -> connect(field.getText()));
        button("Losowy kod", x + 102, y + 45, 98, () -> field.setText(String.format("%04d", new Random().nextInt(10000))));
        button("Wyjdź z kanału", x, y + 70, 200, () -> { PingMod.NET.leave(); PingMod.PINGS.clear(); });
        int i = 0;
        for (String c : RECENT) button(c, x + 51 * i++, y + 110, 47, () -> connect(c));
    }

    private void button(String label, int x, int y, int w, Runnable r) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> r.run()).dimensions(x, y, w, 20).build());
    }

    private void connect(String c) {
        if (!c.matches("\\d{4}")) return;
        PingMod.PINGS.clear();
        PingMod.NET.join(c);
        RECENT.remove(c);
        RECENT.addFirst(c);
        while (RECENT.size() > 4) RECENT.removeLast();
        clearAndInit();
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int y = height / 4;
        String now = PingMod.NET.code == null ? "Brak kanału" : "Kanał " + PingMod.NET.code + " - " + PingMod.NET.status;
        ctx.drawCenteredTextWithShadow(textRenderer, now, width / 2, y, 0xFFFFFFFF);
        ctx.drawCenteredTextWithShadow(textRenderer, "Ostatnie kanały:", width / 2, y + 97, 0xFFAAAAAA);
    }

    @Override
    public boolean shouldPause() { return false; }
}
