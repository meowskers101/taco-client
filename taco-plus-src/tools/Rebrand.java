import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

public class Rebrand {
    static String txt(String s) {
        if (s == null) return null;
        return s.replace("an Spectre", "a Taco").replace("An Spectre", "A Taco")
                .replace("SPECTRE", "TACO").replace("Spectre", "Taco").replace("spectre", "taco");
    }
    static Object cst(Object v) {
        if (v instanceof String s) return txt(s);
        if (v instanceof Type t) return Type.getType(rm.mapDesc(t.getDescriptor()).isEmpty() ? t.getDescriptor() : t.getDescriptor());
        return v;
    }
    static final Remapper rm = new Remapper() {
        @Override public String map(String internalName) { return txt(internalName); }
        @Override public String mapMethodName(String owner, String name, String desc) { return txt(name); }
        @Override public String mapFieldName(String owner, String name, String desc) { return txt(name); }
        @Override public String mapInvokeDynamicMethodName(String name, String desc) { return name; }
        @Override public Object mapValue(Object v) {
            if (v instanceof String s) return txt(s);
            return super.mapValue(v);
        }
        @Override public String mapAnnotationAttributeName(String desc, String name) { return name; }
    };

    public static void main(String[] a) throws Exception {
        Path in = Path.of(a[0]), out = Path.of(a[1]);
        List<Path> files;
        try (Stream<Path> s = Files.walk(in)) { files = s.filter(Files::isRegularFile).toList(); }
        int classes = 0, texts = 0;
        for (Path p : files) {
            String rel = in.relativize(p).toString().replace('\\', '/');
            String nrel = txt(rel);
            Path dst = out.resolve(nrel);
            Files.createDirectories(dst.getParent());
            byte[] b = Files.readAllBytes(p);
            if (rel.endsWith(".class")) {
                ClassReader cr = new ClassReader(b);
                ClassWriter cw = new ClassWriter(0);
                cr.accept(new ClassRemapper(cw, rm) {
                    @Override public void visitSource(String src, String dbg) { super.visitSource(txt(src), dbg); }
                }, 0);
                Files.write(dst, cw.toByteArray());
                classes++;
            } else if (rel.matches(".*\\.(json|txt|accesswidener|fsh|vsh|glsl|json5|properties|mcmeta|MF)$") && !rel.startsWith("META-INF/jars/")) {
                Files.writeString(dst, txt(Files.readString(p)));
                texts++;
            } else {
                Files.write(dst, b);
            }
        }
        System.out.println("classes=" + classes + " texts=" + texts);
    }
}
