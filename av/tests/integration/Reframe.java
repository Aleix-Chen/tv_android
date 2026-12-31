import java.util.jar.*;
import java.nio.file.*;
import org.objectweb.asm.*;
class Reframe {
 public static void main(String[]args)throws Exception {
  for(String name:args) {
   try(JarFile jar=new JarFile(name)){
    var entries=jar.entries();
    while(entries.hasMoreElements()){
     var e=entries.nextElement(); if(!e.getName().endsWith(".class"))continue;
     var r=new ClassReader(jar.getInputStream(e));
     var w=new ClassWriter(ClassWriter.COMPUTE_FRAMES);
     r.accept(w,ClassReader.SKIP_FRAMES);
     Path file=Path.of("classes",e.getName());
     Files.createDirectories(file.getParent()); Files.write(file,w.toByteArray());
    }
   }
  }
 }
}
