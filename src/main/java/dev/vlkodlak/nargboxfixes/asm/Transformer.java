package dev.vlkodlak.nargboxfixes.asm;

import cpw.mods.fml.relauncher.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.ListIterator;

/**
 * ASM bytecode transformer. Patches three bugs that cannot be fixed via reflection:
 *
 * BUG-4  GuiNewChat     -- chat scroll resets to bottom on every new message
 * BUG-8  WorldRenderer  -- sky colour seam at chunk borders (biome blending)
 * BUG-9  RenderPlayer   -- nametag clips through walls in F5 mode
 *
 * IMPORTANT: This class is loaded very early by FML's SideTransformer using ASM 4.1.
 * All class files in this mod MUST be compiled to version 51 (Java 7).
 * ASM 4.1 throws IllegalArgumentException on version 52 (Java 8) class files.
 */
public class Transformer implements IClassTransformer {

    // Both deobfuscated and obfuscated names for the Nargbox modpack's minecraft.jar
    private static final String GUINEWCHAT_DEOBF    = "net.minecraft.client.gui.GuiNewChat";
    private static final String GUINEWCHAT_OBF      = "ahu";
    private static final String WORLDRENDERER_DEOBF = "net.minecraft.client.renderer.WorldRenderer";
    private static final String WORLDRENDERER_OBF   = "blk";
    private static final String RENDERPLAYER_DEOBF  = "net.minecraft.client.renderer.entity.RenderPlayer";
    private static final String RENDERPLAYER_OBF    = "bkx";

    @Override
    public byte[] transform(String name, byte[] bytes) {
        if (bytes == null) return null;

        if (name.equals(GUINEWCHAT_DEOBF)    || name.equals(GUINEWCHAT_OBF))    return patchChatScroll(bytes);
        if (name.equals(WORLDRENDERER_DEOBF) || name.equals(WORLDRENDERER_OBF)) return patchBiomeBlend(bytes);
        if (name.equals(RENDERPLAYER_DEOBF)  || name.equals(RENDERPLAYER_OBF))  return patchNametagOcclusion(bytes);

        return bytes;
    }

    // -------------------------------------------------------------------------
    // BUG-4: GuiNewChat.printChatMessageWithOptionalDeletion()
    //   Vanilla resets scrollPos to 0 unconditionally on every new message.
    //   Fix: insert a guard -- skip the reset if scrollPos is already > 0.
    // -------------------------------------------------------------------------
    private byte[] patchChatScroll(byte[] bytes) {
        try {
            ClassNode cn = read(bytes);
            for (Object obj : cn.methods) {
                MethodNode mn = (MethodNode) obj;
                // SRG: func_146235_b / obf: a -- the method that appends messages
                if (!mn.name.equals("func_146235_b") && !mn.name.equals("a")
                        && !mn.name.equals("printChatMessageWithOptionalDeletion")) continue;

                ListIterator<AbstractInsnNode> it = mn.instructions.iterator();
                while (it.hasNext()) {
                    AbstractInsnNode insn = it.next();
                    if (insn.getOpcode() != Opcodes.ICONST_0) continue;
                    AbstractInsnNode next = insn.getNext();
                    if (!(next instanceof FieldInsnNode)) continue;
                    FieldInsnNode fi = (FieldInsnNode) next;
                    if (fi.getOpcode() != Opcodes.PUTFIELD) continue;
                    // scrollPos / field_146253_i
                    if (!fi.name.equals("scrollPos") && !fi.name.equals("field_146253_i")) continue;

                    // Guard: if (this.scrollPos > 0) skip the ICONST_0 + PUTFIELD
                    LabelNode skip = new LabelNode();
                    InsnList guard = new InsnList();
                    guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    guard.add(new FieldInsnNode(Opcodes.GETFIELD, fi.owner, fi.name, fi.desc));
                    guard.add(new JumpInsnNode(Opcodes.IFGT, skip));
                    mn.instructions.insertBefore(insn, guard);
                    mn.instructions.add(skip);
                    break;
                }
            }
            return write(cn, false);
        } catch (Exception e) {
            System.err.println("[NargboxFixes] BUG-4 (chat scroll) patch failed: " + e);
            return bytes;
        }
    }

    // -------------------------------------------------------------------------
    // BUG-8: WorldRenderer.updateRenderer()
    //   getBiomeGenAt() is called per-block with no blending, causing visible
    //   sky-colour seams at chunk borders.
    //   Fix: redirect to BiomeBlend.get() which votes across a 3x3 neighbourhood.
    // -------------------------------------------------------------------------
    private byte[] patchBiomeBlend(byte[] bytes) {
        try {
            ClassNode cn = read(bytes);
            for (Object obj : cn.methods) {
                MethodNode mn = (MethodNode) obj;
                if (!mn.name.equals("func_147892_a") && !mn.name.equals("a")
                        && !mn.name.equals("updateRenderer")) continue;

                for (AbstractInsnNode insn : mn.instructions.toArray()) {
                    if (insn.getOpcode() != Opcodes.INVOKEVIRTUAL) continue;
                    MethodInsnNode mi = (MethodInsnNode) insn;
                    // getBiomeGenAt / func_72807_a / obf: a
                    if (!mi.name.equals("getBiomeGenAt") && !mi.name.equals("func_72807_a")
                            && !mi.name.equals("a")) continue;
                    if (!mi.desc.contains("(II)")) continue;

                    mn.instructions.set(insn, new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        "dev/vlkodlak/nargboxfixes/asm/BiomeBlend",
                        "get",
                        "(Ljava/lang/Object;II)Ljava/lang/Object;"
                    ));
                }
            }
            return write(cn, false);
        } catch (Exception e) {
            System.err.println("[NargboxFixes] BUG-8 (biome blend) patch failed: " + e);
            return bytes;
        }
    }

    // -------------------------------------------------------------------------
    // BUG-9: RenderPlayer.renderName()
    //   Nametags render through walls when in F5 (third-person) mode.
    //   Fix: insert an early return at the top of renderName() that checks
    //   OcclusionState.isOccluded(), which is updated every tick by a ray-cast.
    // -------------------------------------------------------------------------
    private byte[] patchNametagOcclusion(byte[] bytes) {
        try {
            ClassNode cn = read(bytes);
            for (Object obj : cn.methods) {
                MethodNode mn = (MethodNode) obj;
                // renderName / func_77029_c / obf: a
                if (!mn.name.equals("renderName") && !mn.name.equals("func_77029_c")
                        && !mn.name.equals("a")) continue;
                // Only match the void renderName(EntityPlayer, String, double, double, double) overload
                if (!mn.desc.contains("String") && !mn.desc.startsWith("(L")) continue;

                AbstractInsnNode first = mn.instructions.getFirst();
                while (first != null && (first instanceof LabelNode
                        || first instanceof LineNumberNode || first instanceof FrameNode)) {
                    first = first.getNext();
                }
                if (first == null) continue;

                LabelNode cont = new LabelNode();
                InsnList guard = new InsnList();
                guard.add(new MethodInsnNode(
                    Opcodes.INVOKESTATIC,
                    "dev/vlkodlak/nargboxfixes/asm/OcclusionState",
                    "isOccluded",
                    "()Z"
                ));
                guard.add(new JumpInsnNode(Opcodes.IFEQ, cont));
                guard.add(new InsnNode(Opcodes.RETURN));
                guard.add(cont);
                mn.instructions.insertBefore(first, guard);
            }
            return write(cn, false);
        } catch (Exception e) {
            System.err.println("[NargboxFixes] BUG-9 (nametag occlusion) patch failed: " + e);
            return bytes;
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------
    private static ClassNode read(byte[] bytes) {
        ClassNode cn = new ClassNode();
        new ClassReader(bytes).accept(cn, 0);
        return cn;
    }

    private static byte[] write(ClassNode cn, boolean frames) {
        int flags = frames
            ? ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES
            : ClassWriter.COMPUTE_MAXS;
        ClassWriter cw = new ClassWriter(flags);
        cn.accept(cw);
        return cw.toByteArray();
    }
}
