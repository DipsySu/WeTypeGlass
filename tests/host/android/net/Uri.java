package android.net;
public record Uri(String s) { public static Uri parse(String s){return new Uri(s);} }
