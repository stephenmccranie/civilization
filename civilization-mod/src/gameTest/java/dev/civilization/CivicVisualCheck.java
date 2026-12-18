package dev.civilization;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;

/** Disposable menu/network fixture; never included in the production JAR. */
final class CivicVisualCheck {
    private static int ticks;
    /** The Hearth stands clear of the counter and table, facing north, its bays reaching five blocks to either side. */
    private static final BlockPos HEARTH = new BlockPos(30, 101, 12), SHOP = new BlockPos(14, 101, 0);
    private static HearthBlockEntity hearth(net.minecraft.server.MinecraftServer server) { return (HearthBlockEntity)server.overworld().getBlockEntity(HEARTH); }
    /** Builds the Hearth's sections up to the end of stage `n` as a creative player, unpaid. */
    private static void build(net.minecraft.server.MinecraftServer server, int n) {
        var p = server.getPlayerList().getPlayers().getFirst(); var h = hearth(server); var model = MachineModel.HEARTH;
        p.teleportTo(server.overworld(), HEARTH.getX() + .5, HEARTH.getY(), HEARTH.getZ() - 3.5, java.util.Set.of(), 0, 0);
        p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        for (int part = 0; part < model.stages.get(n - 1); part++) if (!h.build().has(part)) ModeledMachine.build(h, p, model.section(part).sample());
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        if (model.stage(h.build().sections) != n) throw new IllegalStateException("Stage " + n + " did not build: " + Integer.toBinaryString(h.build().sections));
    }
    /** Looks at the Hearth from its front left, far enough back to take in the great hearth's stack. */
    private static void view(net.minecraft.server.MinecraftServer server, double distance) {
        var p = server.getPlayerList().getPlayers().getFirst();
        p.teleportTo(server.overworld(), HEARTH.getX() + .5 + distance * .45, HEARTH.getY() + 1.5, HEARTH.getZ() - distance, java.util.Set.of(), 24, -8);
    }
    private static void tier(net.minecraft.server.MinecraftServer server, int tier, int fill) {
        var c = CivicData.get(server).claims.get(CivicService.address(server.overworld(), HEARTH));
        if (c == null || c.tier != tier || c.energy == 0 || hearth(server).fill() != fill || !hearth(server).working())
            throw new IllegalStateException("The hearth is not burning at tier " + tier + " with heap " + fill + ": " + (c == null ? "no claim" : c.tier + ", " + c.coal() + " Coal, heap " + hearth(server).fill()));
    }
    static void tick(Minecraft mc) {
        ticks++; var server = mc.getSingleplayerServer();
        if (ticks == 100) {
            mc.options.pauseOnLostFocus = false; mc.options.guiScale().set(3); mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            server.execute(() -> {
                var level = server.overworld(); var p = server.getPlayerList().getPlayers().getFirst();
                p.getInventory().clearContent(); p.getInventory().setItem(7,CivicContent.HEARTH_ITEM.toStack()); p.getInventory().setItem(8,CivicContent.SHOP_ITEM.toStack());
                level.setDayTime(6000);
                for (var q : BlockPos.betweenClosed(HEARTH.offset(-8, -1, -16), HEARTH.offset(12, 12, 6)))
                    level.setBlockAndUpdate(q, q.getY() < HEARTH.getY() ? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState() : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(HEARTH, CivicContent.HEARTH.get().defaultBlockState());
                build(server, 1); view(server, 9);
            });
        }
        if (ticks == 110) server.execute(() -> {
            var p = server.getPlayerList().getPlayers().getFirst(); var d = CivicData.get(server); var c = CivicService.claim(d, CivicService.address(server.overworld(), HEARTH));
            for (int i = 0; i < 14; i++) CivicService.feed(d, c, p, KilnContent.MINERAL_COAL.toStack(64), System.currentTimeMillis());
            // Each feed tops the bays up with whole Coal, so the last leaves them within a Coal of full.
            if (c.coal() < CivicService.MAX_RESERVE - 1 || !d.owns(c.owner, p.getUUID())) throw new IllegalStateException("Feeding did not fill and light the hearth for its feeder: " + c.coal());
        });
        if (ticks == 140) { server.execute(() -> tier(server, 1, 8)); shot(mc, "hearth-1"); }
        if (ticks == 145) server.execute(() -> { build(server, 2); view(server, 11); });
        if (ticks == 175) { server.execute(() -> tier(server, 2, 8)); shot(mc, "hearth-2"); }
        if (ticks == 180) server.execute(() -> { build(server, 3); view(server, 14); });
        if (ticks == 210) {
            server.execute(() -> {
                tier(server, 3, 4);
                var c = CivicData.get(server).claims.get(CivicService.address(server.overworld(), HEARTH));
                if (c.coal() < CivicService.MAX_RESERVE - 1 - 96 - 384 || c.coal() >= CivicService.MAX_RESERVE - 96 - 384) throw new IllegalStateException("Rising did not draw both warm-ups: " + c.coal());
            });
            shot(mc, "hearth-3");
        }
        // The coal in the bays and bunker, from in front of the apron.
        if (ticks == 212) { mc.options.hideGui = true; server.execute(() -> {
            var p = server.getPlayerList().getPlayers().getFirst(); var stand = HEARTH.offset(0, 2, -5);
            server.overworld().setBlockAndUpdate(stand, net.minecraft.world.level.block.Blocks.BARRIER.defaultBlockState());
            p.getInventory().offhand.set(0, net.minecraft.world.item.ItemStack.EMPTY);
            p.teleportTo(server.overworld(), stand.getX() + .5, stand.getY() + 1, stand.getZ() + .5, java.util.Set.of(), 0, 38);
        }); }
        if (ticks == 225) shot(mc, "hearth-bays");
        if (ticks == 226) { mc.options.hideGui = false; server.execute(() -> { server.overworld().removeBlock(HEARTH.offset(0, 2, -5), false); server.overworld().setDayTime(18000); view(server, 14); }); }
        if (ticks == 245) shot(mc, "hearth-night");
        if (ticks == 250) server.execute(() -> {
            var p = server.getPlayerList().getPlayers().getFirst(); server.overworld().setDayTime(6000);
            p.teleportTo(server.overworld(), HEARTH.getX() + .5, HEARTH.getY(), HEARTH.getZ() - 2.5, java.util.Set.of(), 0, 10);
            HearthMenu.open(p, hearth(server));
        });
        if (ticks == 270) {
            if (!(mc.player.containerMenu instanceof HearthMenu m) || (m.state.flags() & HearthMenu.OWNER) == 0 || !m.state.header().getFirst().startsWith("Kindling") && !m.state.header().getFirst().startsWith("Rising"))
                throw new IllegalStateException("Hearth menu did not synchronize its owner's view");
            dev.civilization.client.CarryUiCheck.assertLayout(mc, false); shot(mc, "hearth-menu");
            mc.screen.mouseClicked(mc.getWindow().getGuiScaledWidth() / 2.0 + 100, (mc.getWindow().getGuiScaledHeight() - 168) / 2.0 + 18, 0);
        }
        if (ticks == 280) {
            dev.civilization.client.CarryUiCheck.assertLayout(mc, false); shot(mc, "whitelist");
            server.execute(() -> {
                var p = server.getPlayerList().getPlayers().getFirst(); var level = server.overworld();
                for (var q : BlockPos.betweenClosed(new BlockPos(10, 100, -4), new BlockPos(16, 100, 2))) level.setBlockAndUpdate(q, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                p.closeContainer(); p.teleportTo(level, 13, 101, -2, java.util.Set.of(), 0, 0);
                level.setBlockAndUpdate(SHOP, CivicContent.SHOP.get().defaultBlockState()); CivicService.placedShop(level, SHOP, p);
                var shop = CivicData.get(server).shops.get(CivicService.address(level, SHOP)); shop.owner = CivicService.personal(p); shop.template = Items.BREAD.getDefaultInstance(); shop.amount = 4; shop.price = 2; shop.inventory.set(0, KilnContent.MINERAL_COAL.toStack(16)); shop.inventory.set(1, Items.BREAD.getDefaultInstance().copyWithCount(8));
                CivicMenu.open(p, CivicService.address(level, SHOP));
            });
        }
        if (ticks == 290) {
            var field=mc.screen.children().stream().filter(c->c instanceof net.minecraft.client.gui.components.EditBox).map(c->(net.minecraft.client.gui.components.EditBox)c).findFirst().orElseThrow();
            field.setFocused(true); field.setValue("65"); mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER,0,0);
        }
        if (ticks == 300) {
            if (!(mc.player.containerMenu instanceof CivicMenu m) || m.amount()!=65) throw new IllegalStateException("Typed quantity did not synchronize: " + mc.screen + ", " + (mc.player.containerMenu instanceof CivicMenu m ? m.amount() + " revision " + m.revision() + " manager " + m.manager() : mc.player.containerMenu));
            if (mc.player.containerMenu.getType() != CivicContent.SHOP_MENU.get() || !mc.player.containerMenu.getSlot(27).getItem().is(Items.BREAD)) throw new IllegalStateException("Shop offer did not synchronize");
            dev.civilization.client.CarryUiCheck.assertLayout(mc, false); shot(mc, "shop");
        }
        if (ticks == 305) {
            // Real client click path: pick stock onto cursor, set a ghost outside the chest bounds.
            mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, 1, 0, net.minecraft.world.inventory.ClickType.PICKUP, mc.player);
        }
        if (ticks == 315) {
            double x = mc.getWindow().getGuiScaledWidth()/2.0 - 88 + 222;
            double y = (mc.getWindow().getGuiScaledHeight()-168)/2.0 + 40;
            mc.screen.mouseClicked(x,y,0); mc.screen.mouseReleased(x,y,0);
        }
        if (ticks == 320) {
            double x = mc.getWindow().getGuiScaledWidth()/2.0 - 88 + 246;
            double y = (mc.getWindow().getGuiScaledHeight()-168)/2.0 + 58;
            mc.screen.mouseClicked(x,y,0); mc.screen.mouseReleased(x,y,0);
        }
        if (ticks == 330) {
            if (!mc.player.containerMenu.getSlot(28).getItem().is(Items.BREAD) || mc.player.containerMenu.getCarried().getCount()!=8) throw new IllegalStateException("Real ghost click consumed cursor or failed to configure");
            shot(mc,"ghost-click");
        }
        if (ticks == 340) server.execute(() -> {
            var p=server.getPlayerList().getPlayers().getFirst();p.closeContainer();
            var at=new BlockPos(12,101,-4);var level=server.overworld();level.setBlockAndUpdate(at,CivicContent.TABLE.get().defaultBlockState());
            for(var pos:SurveyTable.positions(level,at))if(!pos.equals(at))level.setBlockAndUpdate(pos,CivicContent.TABLE_PART.get().defaultBlockState());
            var table=(SurveyBlockEntity)level.getBlockEntity(at);table.sample(4096);table.complete=true;
            SurveyMenu.open(p,at);

        });
        if(ticks==360){
            if(!(mc.player.containerMenu instanceof SurveyMenu m)||m.snapshot==null||m.snapshot.markers().size()<2)throw new IllegalStateException("Survey table did not synchronize");
            mc.screen.mouseClicked((mc.getWindow().getGuiScaledWidth()-416)/2.0+140,(mc.getWindow().getGuiScaledHeight()-304)/2.0+154,0);
        }
        if(ticks==370)shot(mc,"map");
        if (ticks == 380) server.execute(() -> {
            var p = server.getPlayerList().getPlayers().getFirst(); p.closeContainer(); var d = CivicData.get(server);
            
            for(int x=10;x<=16;x++) for(int z=-1;z<=2;z++) server.overworld().setBlockAndUpdate(new BlockPos(x,100,z),net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState());
            p.teleportTo(server.overworld(),17,103,-5,java.util.Set.of(),38,26);
        });
        if (ticks == 385) mc.options.hideGui=true;
        if (ticks == 415) shot(mc,"blocks");
        if(ticks==420)server.execute(()->{var p=server.getPlayerList().getPlayers().getFirst();p.teleportTo(server.overworld(),14,104,-7,java.util.Set.of(),20,49);});
        if(ticks==445){var table=mc.level.getBlockEntity(new BlockPos(12,101,-4));if(!(table instanceof SurveyBlockEntity t)||!t.complete||t.markers.size()<2||java.util.Arrays.stream(t.terrain).allMatch(c->c==0))throw new IllegalStateException("In-world table survey not synchronized");shot(mc,"table");}
        if(ticks==450)server.execute(()->{var d=CivicData.get(server);server.overworld().removeBlock(HEARTH, false); d.shops.remove(CivicService.address(server.overworld(), SHOP)); d.rebuildIndex(); d.setDirty();server.overworld().removeBlock(new BlockPos(13,101,-3),false);var p=server.getPlayerList().getPlayers().getFirst();p.teleportTo(server.overworld(),12.5,102,-6,java.util.Set.of(),0,30);});
        if(ticks==455)mc.options.hideGui=false;
        if(ticks==475)shot(mc,"table-guide");
        if (ticks > 485) mc.stop();
    }
    private static void shot(Minecraft mc, String name) { Screenshot.grab(mc.gameDirectory, "civic-" + name + ".png", mc.getMainRenderTarget(), message -> com.mojang.logging.LogUtils.getLogger().info("{}", message.getString())); }
}
