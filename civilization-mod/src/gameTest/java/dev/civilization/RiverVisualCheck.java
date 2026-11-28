package dev.civilization;
import dev.civilization.client.PhotonRivers;
import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
/**
 * Photon runs river waves downstream: a channel DEPTH blocks deep runs south down a straight reach, round a quarter
 * bend of radius BEND about the origin and out to the west, where it drops a block at x DROP and its water runs over
 * the edge in a sloping lip. Its line is handed to the client as the server would send it. Each shot is a run of
 * screenshots two ticks apart; looking south, screen right is west, and looking straight down, screen up is south,
 * so the reach's waves run up the screen, the bend's run up and right, and the exit's and the lip's run right.
 * The still shots repeat views with no line, where Photon's own waves run one way everywhere. One view is from under
 * the reach, and the last two are of a fall FALL blocks high built on the bank inside the bend as the first begins:
 * from close by, then from sixty blocks off, where its rush has faded but its rumble and its mist have not.
 */
final class RiverVisualCheck {
    private static final int BEND=40,REACH=36,HALF=7,DEPTH=5,DROP=-11,FALL=16,Y=200,START=120,STEP=110,SETTLE=70;
    private record Shot(String name,double x,double y,double z,float yaw,float pitch,boolean lines,int frames){}
    private static final Shot[] SHOTS={
            new Shot("low",BEND+.5,Y+3,-REACH-3,0,20,true,16),
            new Shot("reach",BEND+.5,Y+7,-18.5,0,90,true,3),
            new Shot("bend",BEND*.71,Y+7,BEND*.71,0,90,true,3),
            new Shot("exit",-18.5,Y+7,BEND+.5,0,90,true,3),
            new Shot("rapids",DROP+.5,Y+3,BEND-HALF-3,0,30,true,8),
            new Shot("rapids-low",-2.5,Y+2,BEND+.5,90,25,true,16),
            new Shot("under",BEND+.5,Y-3.5,-18.5,0,-40,true,3),
            new Shot("reach-still",BEND+.5,Y+7,-18.5,0,90,false,3),
            new Shot("exit-still",-18.5,Y+7,BEND+.5,0,90,false,3),
            new Shot("rapids-still",DROP+.5,Y+3,BEND-HALF-3,0,30,false,8),
            new Shot("low-still",BEND+.5,Y+3,-REACH-3,0,20,false,16),
            new Shot("fall",20.5,Y+6,-1.5,75,-5,false,16),
            new Shot("fall-far",60.5,Y+10,-8.5,90,5,false,3)};
    private static int ticks,laid,churned,misted,muffled;
    /** A basin of water nine blocks wide on a stone tower, open to the east, where it pours over and falls to the bank: built already falling, so the shot is of a fall that has settled. */
    private static void fall(net.minecraft.server.MinecraftServer server){server.execute(()->{var l=server.overworld();var pos=new BlockPos.MutableBlockPos();
        for(int x=-5;x<=-1;x++)for(int z=-13;z<=-3;z++)for(int y=Y+1;y<=Y+FALL;y++){
            boolean basin=y==Y+FALL&&x>-5&&z>-13&&z<-3;
            l.setBlock(pos.set(x,y,z),(basin?Blocks.WATER:Blocks.STONE).defaultBlockState(),3);
        }
        for(int z=-12;z<=-4;z++)for(int y=Y+1;y<=Y+FALL;y++)l.setBlock(pos.set(0,y,z),Blocks.WATER.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,y==Y+FALL?1:8),3);
        });}
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
    /** Distance across from the channel's centreline. */
    private static double across(double x,double z){
        double reach=z<0?Math.hypot(x-BEND,Math.max(0,-REACH-z)):Double.MAX_VALUE;
        double exit=x<0?Math.hypot(z-BEND,Math.max(0,-REACH-x)):Double.MAX_VALUE;
        double bend=x>=0&&z>=0?Math.abs(Math.hypot(x,z)-BEND):Double.MAX_VALUE;
        return Math.min(bend,Math.min(reach,exit));
    }
    /** The channel's line as the server sends one: points 12 blocks apart down the reaches and 15 degrees round the bend. */
    private static float[] line(){
        var points=new java.util.ArrayList<float[]>();
        for(int z=-REACH;z<0;z+=12)points.add(new float[]{BEND,z,z+REACH,HALF});
        for(int d=0;d<=90;d+=15){double a=Math.toRadians(d);points.add(new float[]{(float)(BEND*Math.cos(a)),(float)(BEND*Math.sin(a)),(float)(REACH+BEND*a),HALF});}
        for(int x=-12;x>=-REACH;x-=12)points.add(new float[]{x,BEND,(float)(REACH+BEND*Math.PI/2-x),HALF});
        float[] out=new float[points.size()*RiverFlow.POINT];
        for(int k=0;k<points.size();k++)System.arraycopy(points.get(k),0,out,k*RiverFlow.POINT,RiverFlow.POINT);
        return out;
    }
    private static final java.util.List<java.util.concurrent.CompletableFuture<Void>> WRITES=new java.util.ArrayList<>();
    /** Files are written off the render thread, as Minecraft's own screenshots are, so frames keep coming two ticks apart. */
    private static void grab(Minecraft mc,String name){
        var image=Screenshot.takeScreenshot(mc.getMainRenderTarget());
        var file=mc.gameDirectory.toPath().resolve("screenshots").resolve(name);
        WRITES.add(java.util.concurrent.CompletableFuture.runAsync(()->{
            try(image){java.nio.file.Files.createDirectories(file.getParent());image.writeToFile(file);}
            catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        },net.minecraft.Util.ioPool()));
    }
    private static void view(Minecraft mc,Shot shot){var server=mc.getSingleplayerServer();server.execute(()->{
        var p=server.getPlayerList().getPlayers().getFirst();p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;p.onUpdateAbilities();
        p.teleportTo(server.overworld(),shot.x,shot.y,shot.z,java.util.Set.of(),shot.yaw,shot.pitch);});}
    static void tick(Minecraft mc){ticks++;var server=mc.getSingleplayerServer();
        if(ticks==100){mc.options.hideGui=true;mc.options.fov().set(70);mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(.3);TemperatureWashConfig.ENABLED.set(false);mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);server.execute(()->{
            var l=server.overworld();
            l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);l.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,server);l.setDayTime(6000);l.setWeatherParameters(100000,0,false,false);
            int lo=-REACH-HALF-6,hi=BEND+HALF+6;var pos=new BlockPos.MutableBlockPos();
            for(int x=lo;x<=hi;x++)for(int z=lo;z<=hi;z++){
                boolean water=across(x+.5,z+.5)<=HALF;
                int top=water&&x<=DROP?Y-1:Y;
                for(int y=Y-DEPTH-2;y<=Y+16;y++){
                    var block=y>Y?Blocks.AIR:y==Y&&!water?Blocks.GRASS_BLOCK:y>top?Blocks.AIR:y>=Y-DEPTH+1?(water?Blocks.WATER:Blocks.DIRT):y==Y-DEPTH&&water?Blocks.MUD:Blocks.STONE;
                    l.setBlock(pos.set(x,y,z),block.defaultBlockState(),2);
                }
            }
            // The water at the top of the drop runs over its edge as it would in a world
            for(int z=lo;z<=hi;z++)if(across(DROP+1.5,z+.5)<=HALF)l.scheduleTick(new BlockPos(DROP+1,Y,z),net.minecraft.world.level.material.Fluids.WATER,1);
        });}
        int shot=(ticks-START)/STEP,at=(ticks-START)%STEP;
        if(ticks<START||shot>SHOTS.length)return;
        if(shot==SHOTS.length){
            if(at!=0)return;
            java.util.concurrent.CompletableFuture.allOf(WRITES.toArray(java.util.concurrent.CompletableFuture[]::new)).join();
            require(PhotonRivers.patched,"Photon's translucent program runs river waves downstream");
            com.mojang.logging.LogUtils.getLogger().info("RIVERS VISUAL VERIFIED");mc.stop();return;
        }
        var s=SHOTS[shot];
        boolean fall=s.name.equals("fall"),far=s.name.equals("fall-far"),under=s.name.equals("under");
        if(at==0){PhotonRivers.accept(mc.level,s.lines?new float[][]{line()}:new float[0][]);view(mc,s);if(fall)fall(server);}
        int frame=(at-SETTLE)/2;
        if(at>=SETTLE&&at%2==0&&frame<s.frames)grab(mc,"rivers-"+s.name+"-"+frame+".png");
        // Running water grows foam; water with no current grows none, though foam already afloat lives out its life
        if(at==0){laid=dev.civilization.client.RiverDrift.laid();churned=dev.civilization.client.WhiteWater.laid();misted=dev.civilization.client.WhiteWater.misted();muffled=dev.civilization.client.Underwater.muffled();}
        if(at==STEP-1){int afloat=dev.civilization.client.Foam.afloat(),grown=dev.civilization.client.RiverDrift.laid()-laid;
            require(s.lines?afloat>30&&grown>30:grown==0,(s.lines?"Foam drifts on the running river":"No foam is laid on water that has no current")+": "+grown+" patches laid and "+afloat+" afloat in "+s.name);
            // The river is heard where it runs, white water where it goes over the drop, and no fall rumbles at a single step
            float river=dev.civilization.client.RiverDrift.murmur(),white=dev.civilization.client.WhiteWater.rush(),rumble=dev.civilization.client.WhiteWater.rumble();
            require(s.lines?river>.2f:river==0,(s.lines?"The running river is heard":"Water with no current makes no river sound")+": level "+river+" in "+s.name);
            require(!s.name.startsWith("rapids")||white>.05f&&white<.3f,"White water is heard at the drop, as gently as one step of a block makes it: level "+white+" in "+s.name);
            require(fall?white>.3f&&rumble>.15f:far?white<.1f&&rumble>0:rumble==0,(fall?"A fall rushes and rumbles":far?"From far off a fall's rush has faded and its rumble has not":"A one-block step does not rumble")+": rush "+white+" and rumble "+rumble+" in "+s.name);
            // Mist rises from a fall, as far off as it is heard, and from nothing less; the few puffs counted without
            // one are raised by drops in the world's own terrain beyond the scene, which lies within mist's reach
            int mist=dev.civilization.client.WhiteWater.misted()-misted;
            require(fall||far?mist>60:mist<20,(fall||far?"A fall raises mist":"A one-block step raises no mist")+": "+mist+" puffs in "+s.name);
            // What is heard as white water is seen as white water, whether or not its river has a line
            int foamed=dev.civilization.client.WhiteWater.laid()-churned;
            require(!fall&&!s.name.startsWith("rapids")||foamed>20,"Falling water churns foam where it is heard: "+foamed+" patches in "+s.name);
            // Only a camera under the water hears the world through it
            float depth=dev.civilization.client.Underwater.depth();int heard=dev.civilization.client.Underwater.muffled()-muffled;
            require(depth==(under?1:0)&&(!under||heard>0),"The world is muffled under water and nowhere else: depth "+depth+" with "+heard+" sounds muffled in "+s.name);}
    }
}
