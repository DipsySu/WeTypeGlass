package io.github.wetypeglass;

/** Geometry fixtures from the ordinary and resized page containers. */
public final class KeyboardRowsTest {
    public static void main(String[] args) {
        PanelMotion m = new PanelMotion();
        assert m.sample(0,1,1,-110.5f,725,1080) == 1;
        assert Math.abs(m.offset()+20.66f) < .1f;
        assert m.sample(1,0,0,m.offset(),725,1080) == 0 && m.direction() == 1;
        assert m.sample(.24005714f,.7599429f,.7599429f,-83.97369f,725,1080) == 1;
        assert m.sample(.0054571438f,.99454284f,.99454284f,-109.89699f,725,1080) == -1;
        assert m.sample(0,1,1,-110.5f,725,1080) == 0;
        for (float y : new float[]{-110.5f,-97f,-30f,-140f,-200f,0f}) {
            m.reset();
            assert m.sample(0,1,1,y,725,y == -110.5f ? 0 : 1080) == 0;
        }
        m.reset();
        assert m.sample(0,1,1,-110.5f,628,1080) == 0;
        assert m.sample(0,1,1,-110.5f,725,1080) == 0; // need a new endpoint
        m.reset();
        assert m.sample(0,1,1,-110.5f,725,1080) == 1;
        assert m.sample(.5f,.2f,.5f,-55.25f,725,1080) == 0;
        m.reset();
        assert m.sample(0,1,1,-34.5f,573,1080) == 1;
        assert m.sample(.058742866f,.9412571f,.9412571f,-32.47337f,573,1080) == 1;
        assert m.sample(.030499995f,.9695f,.9695f,-33.44775f,573,1080) == -1;
        float compact = KeyboardRows.extra(1080,801,160,573);
        assert Math.abs((651+2.5f*compact)*1080f/1272f-518.5f) < 1f;
        for (int width : new int[]{720,1080,1272,1440}) {
            float scale = width/1272f;
            for (int page : new int[]{675,789,853}) {
                int h = Math.round(scale*page);
                float change = KeyboardRows.extra(width,Math.round((page+268)*scale),Math.round(188*scale),h);
                assert Math.abs(change*4+740-page)*scale < .51f;
                m.reset();
                float delta = (h-Math.round(scale*594f))*.5f;
                assert m.sample(0,1,1,-delta,h,width) == 1;
                assert m.sample(.63f,.37f,.37f,-.37f*delta,h,width) == 1;
                assert m.sample(.37f,.63f,.63f,-.63f*delta,h,width) == -1;
            }
        }
        assert KeyboardRows.extra(1080,856,160,628) == 0f;
        assert KeyboardRows.extra(1080,868,160,628) == 0f;  // only bottom padding changed
        assert KeyboardRows.extra(1272,1008,188,740) == 0f;
        assert KeyboardRows.extra(1440,1157,213,838) == 0f;
        float extra = KeyboardRows.extra(1080,953,160,725);
        float unit = 1080f/1272;
        int[] measured = {249,431,613,795};
        int[] centres = {280,465,651,837};
        for (int i=0;i<4;i++)
            assert Math.abs((centres[i]+(i+.5f)*extra)*unit-measured[i]) < 1.1f;
        assert Math.abs((651+2.5f*extra)*unit-613f) < 1;
        assert Math.abs((835+3.5f*extra)*unit-794.5f) < 1;
        assert Math.abs((853+3.667f*extra)*unit-812.5f) < 1;
        assert KeyboardRows.extra(1272,928,188,660) == -20f;
        assert KeyboardRows.extra(1272,1136,188,868) == 32f;
        for (int[] x : new int[][]{{0,953,160,725},{1080,0,160,725},{1080,953,0,725},
                {1080,953,165,725},{1080,953,160,0},{1080,953,160,628},
                {1272,1030,188,868},{1272,1136,188,869},{1272,928,188,659},
                {1272,1311,188,1043},{1272,622,188,354},{1272,1200,188,864}})
            assert KeyboardRows.extra(x[0],x[1],x[2],x[3]) == 0f : java.util.Arrays.toString(x);
    }
}
