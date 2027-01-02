package android.graphics;

/** Retain shader identity to check caching. The probe reads uniforms immediately. */
public final class RenderEffect {
    public final RuntimeShader shader;

    private RenderEffect(RuntimeShader shader) { this.shader = shader; }
    public static RenderEffect createRuntimeShaderEffect(RuntimeShader shader,String child) {
        if (!"content".equals(child)) throw new AssertionError("unexpected input");
        return new RenderEffect(shader);
    }
}
