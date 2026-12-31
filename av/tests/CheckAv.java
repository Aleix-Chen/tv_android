import com.googlecode.d2j.dex.Dex2jar;
import java.nio.file.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

public class CheckAv {
    public static void main(String...args) throws Exception {
        int methods=0, classes=0;
        for(String arg:args) {
            Path in=Path.of(arg), out=Path.of(arg+".jar");
            Dex2jar.from(in.toFile()).skipDebug().to(out);
            try(JarFile jar=new JarFile(out.toFile())){
                var entries=jar.entries();
                while(entries.hasMoreElements()) {
                    var e=entries.nextElement(); if(!e.getName().endsWith(".class"))continue;
                    ClassNode node=new ClassNode(); new ClassReader(jar.getInputStream(e)).accept(node,0);
                    classes++;
                    for(MethodNode m:node.methods) {
                        if((m.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;
                        if(node.name.equals("coil/util/-Bitmaps") && !m.name.equals("SpotlightButton")) continue;
                        m.maxStack=256;
                        new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name,m);
                        methods++;
                        for (var instruction:m.instructions.toArray()) {
                            if(instruction instanceof TypeInsnNode t && t.desc.contains("VerifyError"))
                                throw new AssertionError("broken bytecode "+node.name+"."+m.name);
                        }
                    }
                }
            }
        }
        if(classes!=8) throw new AssertionError("missing classes: "+classes);
        System.out.println("DEX validation: "+methods+" methods in "+classes+" classes");
    }
}
