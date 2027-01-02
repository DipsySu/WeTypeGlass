package android.graphics;

import java.util.LinkedHashMap;
import java.util.Map;

/** Test-only capture of the values sent to Android, without a GPU or a window. */
public final class RuntimeShader {
    public static int compiled;
    public final String source;
    public final Map<String,float[]> uniforms = new LinkedHashMap<>();
    public int projections;

    public RuntimeShader(String source) {
        compiled++;
        this.source = source;
    }
    public void setFloatUniform(String name,float value) { setFloatUniform(name,new float[]{value}); }
    public void setFloatUniform(String name,float x,float y) { setFloatUniform(name,new float[]{x,y}); }
    public void setFloatUniform(String name,float x,float y,float z) { setFloatUniform(name,new float[]{x,y,z}); }
    public void setFloatUniform(String name,float x,float y,float z,float w) {
        setFloatUniform(name,new float[]{x,y,z,w});
    }
    public void setInputBuffer(String name, BitmapShader shader) {}

    public void setFloatUniform(String name,float[] value) {
        if ("rampAxis".equals(name)) projections++;
        uniforms.put(name,value.clone());
    }
}
