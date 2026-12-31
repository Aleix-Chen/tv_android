package tv.orson;
import org.robolectric.plugins.DefaultSdkProvider;
import org.robolectric.pluginapi.Sdk;
import org.robolectric.internal.dependency.DependencyResolver;
@javax.annotation.Priority(100)
public class Sdk34 extends DefaultSdkProvider {
 public Sdk34(DependencyResolver repo){super(repo);}
 @Override protected void populateSdks(java.util.TreeMap<Integer,Sdk> sdks){
    super.populateSdks(sdks);
    sdks.entrySet().removeIf(e -> e.getKey()>34);
 }
}
