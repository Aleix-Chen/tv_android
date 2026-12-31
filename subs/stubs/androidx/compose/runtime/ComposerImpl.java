package androidx.compose.runtime;
public class ComposerImpl {
        public native Object consume(ProvidableCompositionLocal key);
        public native void startReplaceGroup(int id);
        public native Object rememberedValue();
        public native void updateRememberedValue(Object obj);
        public native void end(boolean node);
     }
