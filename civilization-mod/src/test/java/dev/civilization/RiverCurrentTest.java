package dev.civilization;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class RiverCurrentTest {
    // A river 20 blocks wide running east for 100 blocks, then south for 100
    private static final float[][] BEND={{0,0,0,10, 100,0,100,10, 100,100,200,10}};
    @Test void waterRunsDownstreamFastestInMidChannelAndRestsAtTheBank(){
        var mid=RiverCurrent.at(BEND,30,0);
        assertEquals(RiverCurrent.SPEED,mid.x,1e-9);assertEquals(0,mid.z,1e-9);assertEquals(0,mid.y);
        assertEquals(RiverCurrent.SPEED*.75,RiverCurrent.at(BEND,30,5).x,1e-9,"Half way to the bank the water keeps three quarters of its speed");
        assertEquals(RiverCurrent.SPEED*.75,RiverCurrent.at(BEND,30,-5).x,1e-9);
        assertEquals(0,RiverCurrent.at(BEND,30,10).length(),"The bank is still");
        assertEquals(0,RiverCurrent.at(BEND,30,40).length(),"Water off the river is still");
    }
    @Test void waterTurnsWithTheBend(){
        var before=RiverCurrent.at(BEND,60,0);
        assertEquals(RiverCurrent.SPEED,before.x,1e-9,"Well above the bend the water runs straight");
        var inside=RiverCurrent.at(BEND,95,5);
        assertEquals(inside.x,inside.z,1e-9,"Where both reaches are as near, the water runs between them");
        assertEquals(RiverCurrent.SPEED*.75,inside.length(),1e-9);
        var after=RiverCurrent.at(BEND,100,60);
        assertEquals(0,after.x,1e-9);assertEquals(RiverCurrent.SPEED,after.z,1e-9);
        // Crossing the bend's corner the direction never jumps
        var last=RiverCurrent.at(BEND,80,2);
        for(double s=0;s<=1;s+=.01){var now=RiverCurrent.at(BEND,80+18*s,2+18*s*s);assertTrue(now.distance(last)<.5,"Flow turns smoothly at "+s);last=now;}
    }
    @Test void theChannelIsTheNearestPointOfTheCentreLine(){
        assertArrayEquals(new double[]{30,0,10},RiverCurrent.channel(BEND,30,25),1e-9,"Square across from the bank");
        assertArrayEquals(new double[]{100,0,10},RiverCurrent.channel(BEND,140,-30),1e-9,"The bend's corner from outside it");
        assertNull(RiverCurrent.channel(new float[0][],5,5));
    }
    @Test void waterWithoutARiverOrADirectionIsStill(){
        assertEquals(0,RiverCurrent.at(new float[0][],5,5).length());
        assertEquals(0,RiverCurrent.at(new float[][]{{0,0,0,10, 0,0,0,10}},0,0).length(),"A chord without length");
        assertEquals(0,RiverCurrent.at(new float[][]{{0,0,0,0, 100,0,100,0}},50,0).length(),"A river without width");
        assertEquals(0,RiverCurrent.at(new float[][]{{0,0,0,10, 100,0,100,10, 0,0,200,10}},100,0).length(),"A line that runs back on itself");
    }
}
