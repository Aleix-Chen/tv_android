import com.googlecode.d2j.dex.*;
import com.googlecode.d2j.reader.*;
import com.googlecode.d2j.visitors.*;
import com.googlecode.d2j.*;
import java.util.jar.*;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

class CheckDex extends DexFileReader {
    CheckDex(Path p)throws IOException{super(p);}
    static Set<String> selected=Set.of("OnlineSubtitleDialogKt$OnlineSubtitleDialog$find$1","OnlineSubtitleRepository$searchAllSources$2","OnlineSubtitleRepository$searchAllSources$2$assrtDeferred$1","OnlineSubtitleRepository$searchAllSources$2$openSubDeferred$1","OnlineSubtitleRepository$downloadAndPrepareSubtitle$2","AssrtSubtitleClient$fetchSubtitleBytes$2","SubtitleCharsetConverter","SmbNasClient$findSidecarSubtitles$2","MediaLibraryRepository$applyMetadataMatch$2","MediaDetailScreenKt$IdentifyDialog$1$1$1$5$1$2$2$1$1","DefaultRenderersFactory","PlayerController$attachListeners$1","PlayerView","MediaFilenameParser","AutoMetadataScraper$Batch","MainActivity","AppContainer","TvForNasApplication","TmdbApiClient$Batch$resolve$2",
        "SmbNasClient$scanMediaFiles$2","MediaLibraryRepository$scan$1","MediaItemEntity","CharsKt","-Bitmaps","-Collections","Okio",
        "PlayerController","MediaDetailScreenKt$MediaDetailScreen$6","LibraryArtworkKt","InfuseComponentsKt$TvFocusButton$4",
        "OnlineSubtitleDialogKt$OnlineSubtitleDialog$1","PlayerScreenKt$SubtitleControls$1","PlayerScreenKt$PlayerScreen$6$1",
        "PlayerScreenKt$PlayerScreen$13$1");
    static Set<String> checked=new HashSet<>(), called=new HashSet<>(), unknown=new TreeSet<>();
    static Map<String,Map<String,Integer>> members=new HashMap<>();
    static Map<String,String> parents=new HashMap<>();
    static String cls(String owner){return owner.substring(1,owner.length()-1);}
    public void accept(DexFileVisitor v,int config) {
        var names=getClassNames();
        for(int i=0;i<names.size();i++){
            String n=names.get(i);
            if(n.startsWith("Ltv/orson/") || selected.contains(n.substring(n.lastIndexOf('/')+1,n.length()-1))) super.accept(v,i,config);
        }
        v.visitEnd();
    }
    static void validate(String owner,String ref,String here) {
        if(!owner.startsWith("tv/orson/")&&!here.startsWith("tv/orson/"))return;
        if(owner.startsWith("android/")||owner.startsWith("java/")||owner.startsWith("javax/")||owner.startsWith("org/xml/")||owner.startsWith("["))return;
        String type=owner;
        while(members.containsKey(type)){
            Integer entry=members.get(type).get(ref);
            if(entry!=null){
                if(!type.startsWith("tv/orson/") && (entry&5)==0) unknown.add("inaccessible "+type+"."+ref);
                called.add(owner+"."+ref);return;
            }
            type=parents.get(type);
        }
        if(type!=null&&type.startsWith("android/"))return;
        if(type!=null&&type.startsWith("java/")){
            try {
                for(var m:Class.forName(type.replace('/','.')).getMethods())
                    if(ref.equals(m.getName()+org.objectweb.asm.Type.getMethodDescriptor(m)))return;
            }catch(Exception ignored){}
        }
        unknown.add(owner+"."+ref+" in "+here);
    }
    public static void main(String...args)throws Exception{
        // org.json is supplied by Android. Verify calls against the SDK's API jar.
        try(JarFile sdk=new JarFile(System.getenv("ANDROID_HOME")+"/platforms/android-35/android.jar")){
            for(String name:List.of("org/json/JSONArray","org/json/JSONObject")){
                ClassNode node=new ClassNode();
                new ClassReader(sdk.getInputStream(sdk.getJarEntry(name+".class"))).accept(node,ClassReader.SKIP_CODE);
                Map<String,Integer> index=new HashMap<>();
                for(MethodNode method:node.methods)index.put(method.name+method.desc,method.access);
                members.put(name,index);
            }
        }
        for(String name:new String[]{"classes","classes2","classes3","classes4"}){
            new DexFileReader(Path.of(name+".dex")).accept(new DexFileVisitor(){
                public DexClassVisitor visit(int access,String owner,String parent,String[] itfs){
                    String o=cls(owner);
                    if(parent!=null)parents.put(o,cls(parent));
                    var index=new HashMap<String,Integer>();
                    if(members.put(o,index)!=null)throw new AssertionError("duplicate "+o);
                    return new DexClassVisitor(){
                        public DexFieldVisitor visitField(int flags,Field field,Object value){
                            index.put(field.getName()+field.getType(),flags);return null;
                        }
                        public DexMethodVisitor visitMethod(int flags,Method method){
                            index.put(method.getName()+method.getDesc(),flags);return null;
                        }
                    };
                }
            },SKIP_CODE|SKIP_DEBUG|SKIP_ANNOTATION|SKIP_FIELD_CONSTANT);
        }
        for(String name:new String[]{"classes","classes4"}){
            Path path=Path.of(name+".jar");
            Dex2jar.from(new CheckDex(Path.of(name+".dex"))).skipDebug().to(path);
            int n=0;
            try(JarFile jar=new JarFile(path.toFile())){
                var entries=jar.entries();
                while(entries.hasMoreElements()){
                    var e=entries.nextElement(); if(!e.getName().endsWith(".class"))continue;
                    ClassNode node=new ClassNode(); new ClassReader(jar.getInputStream(e)).accept(node,0);
                    String simple=node.name.substring(node.name.lastIndexOf('/')+1);
                    checked.add(node.name.startsWith("coil/util/_") ? "-" + simple.substring(1) : simple);
                    for(MethodNode m:node.methods){
                        if((m.access & (Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0)continue;
                        if(!node.name.startsWith("tv/orson/")&&!m.name.startsWith("invoke")&&!Set.of("extractAndConvertToUtf8","MediaDetailScreen","create","initializePlayer","onPlayerError","buildVideoRenderers","setPlayer","<clinit>","metadata","backupMatch","onCreate","access$insert","resolve","saveMetadata","getMetadataSource","getMetadataSourceLabel","HomeScreen","getEpisodeTag","needsTmdb","SpotlightButton","ChoiceRow","LibraryImage","<init>").contains(m.name))continue;
                        m.maxStack=256;
                        try{
                            new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name,m);n++;
                        }catch(Exception error){throw new AssertionError(node.name+"."+m.name,error);}
                        for(var i:m.instructions.toArray()) {
                            if(i instanceof TypeInsnNode t && t.desc.contains("VerifyError"))throw new AssertionError(node.name+"."+m.name+" VerifyError");
                            if(i instanceof MethodInsnNode mi)validate(mi.owner,mi.name+mi.desc,node.name);
                            if(i instanceof FieldInsnNode fi)validate(fi.owner,fi.name+fi.desc,node.name);
                        }
                    }
                }
            }
            System.out.println(name+" methods checked "+n);
        }
        var missing=new HashSet<>(selected);missing.removeAll(checked);
        System.out.println(members.size()+" classes, cross references "+called.size());
        if(!missing.isEmpty())throw new AssertionError(missing);
        if(!unknown.isEmpty())throw new AssertionError(unknown);
    }
}
