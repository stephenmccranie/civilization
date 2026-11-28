package dev.civilization;
import dev.civilization.client.Land;
import dev.civilization.client.PhotonSky;
import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
/**
 * Photon draws the server's sky: the same low shore under dry, humid and rainy districts through a day, then a
 * raised plateau, where mist lies on the land as it does by the sea and glows at dawn, and a tunnel in a ridge on
 * it, which is underground as a cave by the sea is, runs out into darkness, and beyond its lanterns is black until
 * a torch is held, with shaders and without. By the pool at its end the air is a mist the torch lights, and water
 * drips from the rock.
 */
final class SkyVisualCheck {
    private static final int SETTLE=160,PLATEAU=250,HALF=160,TOWER=40,TUNNEL=20,LANTERNS=60,POOL=14,FOV=70;
    // Seen from the tower at dawn the bare plateau is a quarter as bright as the horizon, and under mist nearly half.
    private static final double MISTED=.34;
    // The far end of the tunnel, past the edge of view, out of 255: daylight shows there (151) where Photon does not know it is underground (22).
    private static final double DARK=60;
    // A whole frame out of 255. Unlit rock is 0 where the pack and vanilla each leave it near 11; by a held torch it is near 30.
    private static final double BLACK=3,TORCHLIT=15;
    // The dark down the tunnel past a held torch, out of 255: 1 in dry air, and above 17 in the mist by the pool.
    private static final double MISTY=8;
    private enum View{LOW,PLATEAU,TOWER,TUNNEL,UNLIT,TORCH,DAMP,DAMP_TORCH,UNLIT_PLAIN,TORCH_PLAIN}
    private record Shot(String name,View view,long time,double cloudiness,boolean rain,float yaw,float pitch){}
    private static final Shot[] SHOTS={
        new Shot("sky-dawn-dry",View.LOW,23500,.1,false,-90,-12),
        new Shot("sky-dawn-humid",View.LOW,23500,.8,false,-90,-12),
        new Shot("sky-noon-dry",View.LOW,6000,.1,false,-90,-12),
        new Shot("sky-noon-humid",View.LOW,6000,.8,false,-90,-12),
        new Shot("sky-noon-rain",View.LOW,6000,1,true,-90,-12),
        new Shot("sky-dusk",View.LOW,12600,.45,false,90,-12),
        new Shot("sky-night",View.LOW,18000,.1,false,-90,-30),
        new Shot("sky-plateau-dawn-dry",View.PLATEAU,23500,.1,false,-90,-4),
        new Shot("sky-plateau-dawn-humid",View.PLATEAU,23500,.8,false,-90,-4),
        new Shot("sky-plateau-noon-humid",View.PLATEAU,6000,.8,false,-90,-4),
        new Shot("sky-plateau-from-above",View.TOWER,23500,.8,false,-90,14),
        new Shot("sky-tunnel",View.TUNNEL,6000,.1,false,0,0),
        new Shot("sky-tunnel-unlit",View.UNLIT,6000,.1,false,0,0),
        new Shot("sky-tunnel-torch",View.TORCH,6000,.1,false,0,0),
        new Shot("sky-tunnel-damp",View.DAMP,6000,.1,false,0,0),
        new Shot("sky-tunnel-damp-torch",View.DAMP_TORCH,6000,.1,false,0,0),
        new Shot("sky-tunnel-unlit-plain",View.UNLIT_PLAIN,6000,.1,false,0,0),
        new Shot("sky-tunnel-torch-plain",View.TORCH_PLAIN,6000,.1,false,0,0)};
    private static int ticks,centreX,centreZ,stand;
    private static boolean dripped;
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
    private static void shaders(boolean enabled){try{var iris=Class.forName("net.irisshaders.iris.Iris");var config=iris.getMethod("getIrisConfig").invoke(null);config.getClass().getMethod("setShadersEnabled",boolean.class).invoke(config,enabled);config.getClass().getMethod("save").invoke(config);iris.getMethod("reload").invoke(null);}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}
    private static void weather(ServerLevel l,double cloudiness,boolean rain){
        var w=RegionalWeather.get(l);int x=Math.floorDiv(centreX,RegionalWeather.SIZE),z=Math.floorDiv(centreZ,RegionalWeather.SIZE);
        for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
            var d=w.district(l,net.minecraft.world.level.ChunkPos.asLong(x+dx,z+dz));
            d.rain=rain;d.cooling=rain?1:0;d.coolingAt=w.clock;d.end=w.clock+100_000_000L;
            d.cloudFrom=d.cloudTo=cloudiness;d.cloudStart=w.clock;d.cloudEnd=w.clock+100_000_000L;
        }
        WeatherEvents.sync(l);
    }
    /**
     * A stone plain over every chunk the client holds, with dark posts running east from the viewer, a tower behind
     * them, and to the south a stone ridge with a sealed tunnel through it that runs to the plain's edge, lit by
     * lanterns for its first {@link #LANTERNS} blocks and by nothing beyond, with a pool in the floor of its last
     * {@link #POOL}.
     */
    private static void plateau(ServerLevel l){
        var stone=Blocks.STONE.defaultBlockState();var post=Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        for(int x=centreX-HALF;x<=centreX+HALF;x++)for(int z=centreZ-HALF;z<=centreZ+HALF;z++)l.setBlock(new BlockPos(x,PLATEAU-1,z),stone,2|16);
        for(int east=12;east<=132;east+=24)for(int z:new int[]{-8,-7,7,8})for(int y=0;y<10;y++)for(int i=0;i<2;i++)
            l.setBlock(new BlockPos(centreX+east+i,PLATEAU+y,centreZ+z),post,2|16);
        for(int y=0;y<TOWER;y++)for(int i=0;i<3;i++)for(int k=0;k<3;k++)l.setBlock(new BlockPos(centreX-12+i,PLATEAU+y,centreZ-1+k),post,2|16);
        for(int along=0;along<=HALF-TUNNEL;along++)for(int x=-6;x<=6;x++)for(int y=0;y<4+Land.COVER;y++){
            boolean inside=Math.abs(x)<=2&&y<4&&along>0&&along<HALF-TUNNEL,lantern=inside&&y==0&&x==2&&along%24==12&&along<=LANTERNS;
            l.setBlock(new BlockPos(centreX+x,PLATEAU+y,centreZ+TUNNEL+along),lantern?Blocks.LANTERN.defaultBlockState():inside?Blocks.AIR.defaultBlockState():stone,2|16);
        }
        for(int along=HALF-TUNNEL-POOL;along<HALF-TUNNEL;along++)for(int x=-2;x<=2;x++){
            // Two blocks of rock under the pool: water over one block of it drips from the underside.
            for(int y=2;y<=3;y++)l.setBlock(new BlockPos(centreX+x,PLATEAU-y,centreZ+TUNNEL+along),stone,2|16);
            l.setBlock(new BlockPos(centreX+x,PLATEAU-1,centreZ+TUNNEL+along),Blocks.WATER.defaultBlockState(),2|16);
        }
    }
    private static void stage(ServerLevel l,Shot shot){
        l.setDayTime(shot.time());weather(l,shot.cloudiness(),shot.rain());
        var p=l.getServer().getPlayerList().getPlayers().getFirst();
        p.setItemInHand(InteractionHand.MAIN_HAND,shot.view()==View.TORCH||shot.view()==View.TORCH_PLAIN||shot.view()==View.DAMP_TORCH?new ItemStack(Items.TORCH):ItemStack.EMPTY);
        switch(shot.view()){
            case LOW->p.teleportTo(l,centreX+.5,stand+1,centreZ+.5,java.util.Set.of(),shot.yaw(),shot.pitch());
            case PLATEAU->p.teleportTo(l,centreX+.5,PLATEAU,centreZ+.5,java.util.Set.of(),shot.yaw(),shot.pitch());
            case TOWER->p.teleportTo(l,centreX-10.5,PLATEAU+TOWER,centreZ+.5,java.util.Set.of(),shot.yaw(),shot.pitch());
            case TUNNEL->p.teleportTo(l,centreX+.5,PLATEAU,centreZ+TUNNEL+3.5,java.util.Set.of(),shot.yaw(),shot.pitch());
            // Four blocks short of the pool.
            case DAMP,DAMP_TORCH->p.teleportTo(l,centreX+.5,PLATEAU,centreZ+HALF-POOL-3.5,java.util.Set.of(),shot.yaw(),shot.pitch());
            // Forty blocks past the last lantern, whose light reaches fifteen, and more than Land.WET from the pool.
            case UNLIT,TORCH,UNLIT_PLAIN,TORCH_PLAIN->p.teleportTo(l,centreX+.5,PLATEAU,centreZ+TUNNEL+LANTERNS+40.5,java.util.Set.of(),shot.yaw(),shot.pitch());
        }
    }
    /** Drops hanging, falling or splashing, apart from the specks still water gives off. */
    private static long drips(Minecraft mc){try{var held=net.minecraft.client.particle.ParticleEngine.class.getDeclaredField("particles");held.setAccessible(true);
        return ((java.util.Map<?,?>)held.get(mc.particleEngine)).values().stream().flatMap(kind->((java.util.Collection<?>)kind).stream()).filter(p->p instanceof net.minecraft.client.particle.DripParticle).count();
    }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}
    private static double light(com.mojang.blaze3d.platform.NativeImage image,double top,double bottom,double left,double right){
        double sum=0;int n=0;
        for(int y=(int)(image.getHeight()*top);y<image.getHeight()*bottom;y+=3)for(int x=(int)(image.getWidth()*left);x<image.getWidth()*right;x+=3){
            int abgr=image.getPixelRGBA(x,y);sum+=.2126*(abgr&255)+.7152*(abgr>>8&255)+.0722*(abgr>>16&255);n++;
        }
        return sum/n;
    }
    static void tick(Minecraft mc){ticks++;var server=mc.getSingleplayerServer();
        // Brightness is set to its brightest, where an unlit cave shows most.
        if(ticks==100){mc.options.hideGui=true;mc.options.renderDistance().set(8);mc.options.fov().set(FOV);mc.options.fovEffectScale().set(0.);mc.options.gamma().set(1.);TemperatureWashConfig.ENABLED.set(false);mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            centreX=40;centreZ=40;
            server.execute(()->{var l=server.overworld();l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);l.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,server);l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);
                // A stone to stand on, two blocks clear of the water the low view looks across.
                stand=l.getHeight(Heightmap.Types.MOTION_BLOCKING,centreX,centreZ)+1;
                for(int y=stand-1;y<=stand;y++)l.setBlockAndUpdate(new BlockPos(centreX,y,centreZ),Blocks.STONE.defaultBlockState());});}
        int step=ticks-120;if(step<0)return;
        int index=step/SETTLE,phase=step%SETTLE;
        if(index>SHOTS.length||index==SHOTS.length&&phase>0)return;
        if(index==SHOTS.length){
            require(PhotonSky.missing().isEmpty(),"Photon draws the server's sky; not rewritten: "+PhotonSky.missing());
            com.mojang.logging.LogUtils.getLogger().info("SKY VISUAL VERIFIED");mc.stop();return;
        }
        var shot=SHOTS[index];
        // A drop falls every second or two by the pool, so one is looked for through both shots there.
        if(shot.view()==View.DAMP||shot.view()==View.DAMP_TORCH)dripped|=drips(mc)>0;
        // Shaders go off once the torch is put away: chunks redrawn while it is still held keep its light.
        if(phase==40&&shot.view()==View.UNLIT_PLAIN)shaders(false);
        if(phase==0){
            server.execute(()->{var l=server.overworld();
                if(shot.view()!=View.LOW&&l.getBlockState(new BlockPos(centreX,PLATEAU-1,centreZ)).isAir())plateau(l);
                stage(l,shot);});
        }
        if(phase==SETTLE-1)try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            var dir=mc.gameDirectory.toPath().resolve("screenshots");java.nio.file.Files.createDirectories(dir);image.writeToFile(dir.resolve(shot.name()+".png"));
            if(shot.view()==View.LOW)return;
            // The plateau below the tower beside the horizon it looks out to, the tunnel's far end, and the whole frame.
            double glow=light(image,.7,.88,.1,.9)/light(image,.38,.48,.3,.7),end=light(image,.485,.515,.49,.51),frame=light(image,0,1,0,1);
            com.mojang.logging.LogUtils.getLogger().info("SKY "+shot.name()+" land="+Land.level(1)+" underground="+Land.underground(1)+" glow="+glow+" damp="+Land.damp(1)+" drips="+drips(mc)+" end="+end+" frame="+frame);
            boolean open=shot.view()==View.PLATEAU||shot.view()==View.TOWER;
            // Only the open views stand far enough from the plateau's edge for all the ground in reach to be plateau.
            if(open)require(Math.abs(Land.level(1)-PLATEAU)<1,"The land's level follows the plateau the viewer stands on: "+Land.level(1));
            require(open?Land.underground(1)<.05:Land.underground(1)>.95,"The open plateau is not underground and the tunnel in it is: "+Land.underground(1));
            boolean damp=shot.view()==View.DAMP||shot.view()==View.DAMP_TORCH;
            require(damp?Land.damp(1)>.7:Land.damp(1)<.05,"The air is damp by the pool and nowhere else: "+Land.damp(1));
            require(damp||drips(mc)==0,"Nothing drips in dry air");
            switch(shot.view()){
                case TOWER->require(glow>MISTED,"Mist lies on the raised plateau and glows below the tower: "+glow);
                case TUNNEL->require(end<DARK,"The tunnel runs out into darkness, not daylight: "+end);
                case UNLIT,DAMP,UNLIT_PLAIN->require(frame<BLACK,"Rock that no light reaches is black: "+frame);
                case TORCH,TORCH_PLAIN->require(frame>TORCHLIT,"A held torch lights the rock around it: "+frame);
                case DAMP_TORCH->{
                    require(end>MISTY,"A held torch lights the mist in damp air: "+end);
                    require(dripped,"Water drips from the rock in damp air");
                }
                default->{}
            }
        }catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
    }
}
