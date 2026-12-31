package tv.orson;

public class TestAxis {
    static int checks=0;
    static void eq(long expect, long got) {
        if(expect!=got) throw new AssertionError("Expected "+expect+" got "+got);
        ++checks;
    }
    static void fails(Runnable action) {
        try { action.run(); } catch(IllegalArgumentException ok) { ++checks;return; }
        throw new AssertionError("should have failed");
    }
    public static void main(String...args) {
        SubtitleAxis a=SubtitleAxis.NONE;
        eq(400,a.map(500,100));
        eq(-500,a.map(0,500));
        eq(600,a.map(500,-100));
        // At five minutes the subtitle appears one second early. At ninety
        // minutes the same release is eight seconds early.
        SubtitleAxis first=a.mark(300000,299000);
        eq(299000,first.map(300000,0));
        eq(5399000,first.map(5400000,0));
        SubtitleAxis line=first.mark(5400000,5392000);
        eq(299000,line.map(300000,0));
        eq(5392000,line.map(5400000,0));
        eq(2845500,line.map(2850000,0));
        eq(299000,line.map(300200,200));
        eq(299000,line.map(299800,-200));
        SubtitleAxis viaNudge=first.mark(5400000,first.map(5400000,7000));
        eq(line.map(900000,0),viaNudge.map(900000,0));
        SubtitleAxis late=a.mark(0,100).mark(60000,60300);
        eq(30200,late.map(30000,0));
        eq(120500,late.map(120000,0));
        SubtitleAxis restored=SubtitleAxis.restore(line.encode());
        eq(line.map(5000,0),restored.map(5000,0));
        eq(line.map(5000000,0),restored.map(5000000,0));
        SubtitleAxis rate=a.mark(0,0).mark(250000,239760);
        for(long i=0; i<7200000; i+=144)eq(Math.round(i*23.976/25.0),rate.map(i,0));
        SubtitleAxis restart=restored.mark(40000,39000);
        eq(44000,restart.map(45000,0));
        fails(()->a.mark(-1,0));
        fails(()->a.mark(0,-1));
        fails(()->a.mark(Long.MAX_VALUE,1));
        fails(()->first.mark(310000,310000));
        fails(()->first.mark(300000,300000));
        fails(()->first.mark(240000,240000));
        fails(()->first.mark(390000,200000));
        fails(()->first.mark(390000,800000));
        for(String key:new String[]{null,"","xxx","1,2,2,4","0,1,2,x",first.encode(),"2,3,50000,3","-3,4,6,3,0"}) {
            eq(300, SubtitleAxis.restore(key).map(400,100));
        }
        System.out.println("Subtitle axis checks passed "+checks);
    }
}
