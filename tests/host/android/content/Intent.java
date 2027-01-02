package android.content;
public class Intent {
 public final String action;
 public String target;
 public Intent(String action) { this.action = action; }
 public Intent setPackage(String name) { target = name; return this; }
 public static final int FLAG_GRANT_READ_URI_PERMISSION=1,FLAG_GRANT_PERSISTABLE_URI_PERMISSION=64;
}
