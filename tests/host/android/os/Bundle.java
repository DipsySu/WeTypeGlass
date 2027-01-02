package android.os;
public class Bundle {
 private final java.util.Map<String,Boolean> values=new java.util.HashMap<>();
 public void putBoolean(String k, boolean v){values.put(k,v);}
 public boolean getBoolean(String k, boolean fallback){return values.getOrDefault(k,fallback);}
 private final java.util.Map<String,Object> parcels=new java.util.HashMap<>();
 public void putString(String k,String value){parcels.put(k,value);}
 public String getString(String k){return parcels.get(k) instanceof String value ? value : null;}
 public void putParcelable(String k, Object value){parcels.put(k,value);}
 public <T> T getParcelable(String k,Class<T> type){
     Object v=parcels.get(k);
     return type.isInstance(v)?type.cast(v):null;
 }
}
