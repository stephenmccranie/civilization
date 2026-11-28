package dev.civilization;
import dev.civilization.client.LandLevel;
import dev.civilization.client.PhotonSky;
import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
/**
 * Photon draws the server's sky: the same low shore under dry, humid and rainy districts through a day, then a
 * raised plateau, where mist lies on the land as it does by the sea and glows at dawn.
 */
final class SkyVisualCheck {
    private static final int SETTLE=160,PLATEAU=250,HALF=160,TOWER=40,FOV=70;
    // Seen from the tower at dawn the bare plateau is a quarter as bright as the horizon, and under mist nearly half.
    private static final double MISTED=.34;
    private enum Place{LOW,PLATEAU,TOWER}
    private record Shot(String name,Place place,long time,double cloudiness,boolean rain,float yaw,float pitch){}
    private static final Shot[] SHOTS={
        new Shot("sky-dawn-dry",Place.LOW,23500,.1,false,-90,-12),
        new Shot("sky-dawn-humid",Place.LOW,23500,.8,false,-90,-12),
        new Shot("sky-noon-dry",Place.LOW,6000,.1,false,-90,-12),
        new Shot("sky-noon-humid",Place.LOW,6000,.8,false,-90,-12),
        new Shot("sky-noon-rain",Place.LOW,6000,1,true,-90,-12),
        new Shot("sky-dusk",Place.LOW,12600,.45,false,90,-12),
        new Shot("sky-night",Place.LOW,18000,.1,false,-90,-30),
        new Shot("sky-plateau-dawn-dry",Place.PLATEAU,23500,.1,false,-90,-4),
        new Shot("sky-plateau-dawn-humid",Place.PLATEAU,23500,.8,false,-90,-4),
        new Shot("sky-plateau-noon-humid",Place.PLATEAU,6000,.8,false,-90,-4),
        new Shot("sky-plateau-from-above",Place.TOWER,23500,.8,false,-90,14)};
    private static int ticks,centreX,centreZ,stand;
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
    private static void weather(ServerLevel l,double cloudiness,boolean rain){
        var w=RegionalWeather.get(l);int x=Math.floorDiv(centreX,RegionalWeather.SIZE),z=Math.floorDiv(centreZ,RegionalWeather.SIZE);
        for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
            var d=w.district(l,net.minecraft.world.level.ChunkPos.asLong(x+dx,z+dz));
            d.rain=rain;d.cooling=rain?1:0;d.coolingAt=w.clock;d.end=w.clock+100_000_000L;
            d.cloudFrom=d.cloudTo=cloudiness;d.cloudStart=w.clock;d.cloudEnd=w.clock+100_000_000L;
        }
        WeatherEvents.sync(l);
    }
    /** A stone plain over every chunk the client holds, with dark posts running east from the viewer and a tower behind them. */
    private static void plateau(ServerLevel l){
        var stone=Blocks.STONE.defaultBlockState();var post=Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        for(int x=centreX-HALF;x<=centreX+HALF;x++)for(int z=centreZ-HALF;z<=centreZ+HALF;z++)l.setBlock(new BlockPos(x,PLATEAU-1,z),stone,2|16);
        for(int east=12;east<=132;east+=24)for(int z:new int[]{-8,-7,7,8})for(int y=0;y<10;y++)for(int i=0;i<2;i++)
            l.setBlock(new BlockPos(centreX+east+i,PLATEAU+y,centreZ+z),post,2|16);
        for(int y=0;y<TOWER;y++)for(int i=0;i<3;i++)for(int k=0;k<3;k++)l.setBlock(new BlockPos(centreX-12+i,PLATEAU+y,centreZ-1+k),post,2|16);
    }
    private static void stage(ServerLevel l,Shot shot){
        l.setDayTime(shot.time());weather(l,shot.cloudiness(),shot.rain());
        var p=l.getServer().getPlayerList().getPlayers().getFirst();
        switch(shot.place()){
            case LOW->p.teleportTo(l,centreX+.5,stand+1,centreZ+.5,java.util.Set.of(),shot.yaw(),shot.pitch());
            case PLATEAU->p.teleportTo(l,centreX+.5,PLATEAU,centreZ+.5,java.util.Set.of(),shot.yaw(),shot.pitch());
            case TOWER->p.teleportTo(l,centreX-10.5,PLATEAU+TOWER,centreZ+.5,java.util.Set.of(),shot.yaw(),shot.pitch());
        }
    }
    private static double light(com.mojang.blaze3d.platform.NativeImage image,double top,double bottom,double left,double right){
        double sum=0;int n=0;
        for(int y=(int)(image.getHeight()*top);y<image.getHeight()*bottom;y+=3)for(int x=(int)(image.getWidth()*left);x<image.getWidth()*right;x+=3){
            int abgr=image.getPixelRGBA(x,y);sum+=.2126*(abgr&255)+.7152*(abgr>>8&255)+.0722*(abgr>>16&255);n++;
        }
        return sum/n;
    }
    /** How bright the plateau below the tower is beside the horizon it looks out to: mist lying on it glows in the dawn. */
    private static double glow(com.mojang.blaze3d.platform.NativeImage image){return light(image,.7,.88,.1,.9)/light(image,.38,.48,.3,.7);}
    static void tick(Minecraft mc){ticks++;var server=mc.getSingleplayerServer();
        if(ticks==100){mc.options.hideGui=true;mc.options.renderDistance().set(8);mc.options.fov().set(FOV);mc.options.fovEffectScale().set(0.);TemperatureWashConfig.ENABLED.set(false);mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            centreX=40;centreZ=40;
            server.execute(()->{var l=server.overworld();l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);l.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,server);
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
        if(phase==0)server.execute(()->{var l=server.overworld();
            if(shot.place()!=Place.LOW&&l.getBlockState(new BlockPos(centreX,PLATEAU-1,centreZ)).isAir())plateau(l);
            stage(l,shot);});
        if(phase==SETTLE-1)try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            var dir=mc.gameDirectory.toPath().resolve("screenshots");java.nio.file.Files.createDirectories(dir);image.writeToFile(dir.resolve(shot.name()+".png"));
            if(shot.place()==Place.LOW)return;
            com.mojang.logging.LogUtils.getLogger().info("SKY "+shot.name()+" land="+LandLevel.at(1)+" glow="+glow(image));
            require(Math.abs(LandLevel.at(1)-PLATEAU)<1,"The land's level follows the plateau the viewer stands on: "+LandLevel.at(1));
            if(shot.place()==Place.TOWER)require(glow(image)>MISTED,"Mist lies on the raised plateau and glows below the tower: "+glow(image));
        }catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
    }
}
