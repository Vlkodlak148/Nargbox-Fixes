#!/usr/bin/env bash
# write_stubs.sh -- Writes minimal FML/ASM/MC stub sources and compiles them.
# Called by build.sh. Argument $1 is the output directory for stub classes.

set -e
OUT="$1"
TMP="$(mktemp -d)"

write() {
    local path="$TMP/$1"
    mkdir -p "$(dirname "$path")"
    cat > "$path"
}

# ---- FML stubs ----
write cpw/mods/fml/common/Mod.java << 'EOF'
package cpw.mods.fml.common;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.TYPE)
public @interface Mod {
    String modid(); String name() default ""; String version() default "";
    String dependencies() default ""; boolean clientSideOnly() default false;
    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD) @interface PreInit {}
    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD) @interface Init {}
    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD) @interface PostInit {}
}
EOF

write cpw/mods/fml/common/FMLLog.java << 'EOF'
package cpw.mods.fml.common;
public class FMLLog {
    public static void info(String msg, Object... args) {}
    public static void warning(String msg, Object... args) {}
    public static void severe(String msg, Object... args) {}
}
EOF

write cpw/mods/fml/common/event/FMLPreInitializationEvent.java << 'EOF'
package cpw.mods.fml.common.event;
public class FMLPreInitializationEvent {}
EOF

write cpw/mods/fml/common/event/FMLInitializationEvent.java << 'EOF'
package cpw.mods.fml.common.event;
public class FMLInitializationEvent {}
EOF

write cpw/mods/fml/relauncher/IFMLLoadingPlugin.java << 'EOF'
package cpw.mods.fml.relauncher;
public interface IFMLLoadingPlugin {
    String[] getLibraryRequestClass(); String[] getASMTransformerClass();
    String getModContainerClass(); String getSetupClass();
    void injectData(java.util.Map<String,Object> data);
}
EOF

write cpw/mods/fml/relauncher/Side.java << 'EOF'
package cpw.mods.fml.relauncher;
public enum Side { CLIENT, SERVER }
EOF

write cpw/mods/fml/relauncher/SideOnly.java << 'EOF'
package cpw.mods.fml.relauncher;
import java.lang.annotation.*;
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.METHOD,ElementType.TYPE,ElementType.FIELD,ElementType.CONSTRUCTOR})
public @interface SideOnly { Side value(); }
EOF

write cpw/mods/fml/relauncher/IClassTransformer.java << 'EOF'
package cpw.mods.fml.relauncher;
public interface IClassTransformer { byte[] transform(String name, byte[] bytes); }
EOF

# ---- ASM stubs ----
write org/objectweb/asm/Opcodes.java << 'EOF'
package org.objectweb.asm;
public interface Opcodes {
    int ASM4=4<<16|1<<8;
    int ICONST_0=3,RETURN=177,IFEQ=153,IFGT=157;
    int PUTFIELD=181,GETFIELD=180,INVOKEVIRTUAL=182,INVOKESTATIC=184,ALOAD=25;
}
EOF

write org/objectweb/asm/ClassReader.java << 'EOF'
package org.objectweb.asm;
public class ClassReader {
    public ClassReader(byte[] b) {}
    public void accept(ClassVisitor cv, int flags) {}
}
EOF

write org/objectweb/asm/ClassVisitor.java << 'EOF'
package org.objectweb.asm;
public abstract class ClassVisitor { public ClassVisitor(int api) {} }
EOF

write org/objectweb/asm/ClassWriter.java << 'EOF'
package org.objectweb.asm;
public class ClassWriter extends ClassVisitor {
    public static final int COMPUTE_MAXS=1, COMPUTE_FRAMES=2;
    public ClassWriter(int flags) { super(Opcodes.ASM4); }
    public byte[] toByteArray() { return new byte[0]; }
}
EOF

write org/objectweb/asm/tree/ClassNode.java << 'EOF'
package org.objectweb.asm.tree;
import org.objectweb.asm.*; import java.util.*;
public class ClassNode extends ClassVisitor {
    public List<MethodNode> methods = new ArrayList<MethodNode>();
    public ClassNode() { super(Opcodes.ASM4); }
    public void accept(ClassVisitor cv) {}
}
EOF

write org/objectweb/asm/tree/MethodNode.java << 'EOF'
package org.objectweb.asm.tree;
public class MethodNode { public String name, desc; public InsnList instructions = new InsnList(); }
EOF

write org/objectweb/asm/tree/AbstractInsnNode.java << 'EOF'
package org.objectweb.asm.tree;
public abstract class AbstractInsnNode {
    public int getOpcode() { return 0; }
    public AbstractInsnNode getNext() { return null; }
}
EOF

write org/objectweb/asm/tree/InsnList.java << 'EOF'
package org.objectweb.asm.tree;
import java.util.*;
public class InsnList {
    public void add(AbstractInsnNode n) {}
    public void insertBefore(AbstractInsnNode n, InsnList l) {}
    public void set(AbstractInsnNode n, AbstractInsnNode r) {}
    public AbstractInsnNode getFirst() { return null; }
    public AbstractInsnNode[] toArray() { return new AbstractInsnNode[0]; }
    public ListIterator<AbstractInsnNode> iterator() { return new ArrayList<AbstractInsnNode>().listIterator(); }
}
EOF

write org/objectweb/asm/tree/FieldInsnNode.java << 'EOF'
package org.objectweb.asm.tree;
public class FieldInsnNode extends AbstractInsnNode {
    public String owner, name, desc;
    public FieldInsnNode(int op, String o, String n, String d) {}
}
EOF

write org/objectweb/asm/tree/MethodInsnNode.java << 'EOF'
package org.objectweb.asm.tree;
public class MethodInsnNode extends AbstractInsnNode {
    public String owner, name, desc;
    public MethodInsnNode(int op, String o, String n, String d) {}
}
EOF

write org/objectweb/asm/tree/VarInsnNode.java << 'EOF'
package org.objectweb.asm.tree;
public class VarInsnNode extends AbstractInsnNode { public VarInsnNode(int op, int v) {} }
EOF

write org/objectweb/asm/tree/JumpInsnNode.java << 'EOF'
package org.objectweb.asm.tree;
public class JumpInsnNode extends AbstractInsnNode { public JumpInsnNode(int op, LabelNode l) {} }
EOF

write org/objectweb/asm/tree/InsnNode.java << 'EOF'
package org.objectweb.asm.tree;
public class InsnNode extends AbstractInsnNode { public InsnNode(int op) {} }
EOF

write org/objectweb/asm/tree/LabelNode.java << 'EOF'
package org.objectweb.asm.tree;
public class LabelNode extends AbstractInsnNode {}
EOF

write org/objectweb/asm/tree/LineNumberNode.java << 'EOF'
package org.objectweb.asm.tree;
public class LineNumberNode extends AbstractInsnNode {}
EOF

write org/objectweb/asm/tree/FrameNode.java << 'EOF'
package org.objectweb.asm.tree;
public class FrameNode extends AbstractInsnNode {}
EOF

# ---- Compile all stubs ----
mkdir -p "$OUT"
find "$TMP" -name "*.java" > "$TMP/stubs.txt"
javac -source 7 -target 7 -encoding UTF-8 -d "$OUT" @"$TMP/stubs.txt"
rm -rf "$TMP"
echo "  Stubs compiled to $OUT"
