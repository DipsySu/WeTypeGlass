package io.github.wetypeglass;

import java.util.Locale;
import java.util.StringJoiner;

/** Optional, bounded extension to the legacy 35-number row. No paths or names. */
final class ThemeRamps {
    private ThemeRamps() {}

    static boolean present(ThemeSettings theme) {
        return theme.light.ramp != null || theme.dark.ramp != null || hasPhoto(theme);
    }

    static boolean hasPhoto(ThemeSettings theme) {
        return theme.light.photo != null || theme.dark.photo != null;
    }

    static String packPhoto(PhotoTone photo) {
        return String.format(Locale.ROOT,"p:%06X,%06X,%06X",photo.startArgb()&0xffffff,
                photo.middleArgb()&0xffffff,photo.endArgb()&0xffffff);
    }

    static PhotoTone unpackPhoto(String token) {
        if (token==null || token.length()!=22 || !token.matches("p:[0-9A-F]{6}(,[0-9A-F]{6}){2}"))
            throw new IllegalArgumentException("photo colors");
        return new PhotoTone(0xff000000 | Integer.parseInt(token.substring(2,8),16),
                0xff000000 | Integer.parseInt(token.substring(9,15),16),
                0xff000000 | Integer.parseInt(token.substring(16),16));
    }

    static String pack(ColorRamp ramp) {
        if (ramp == null) return "-";
        StringJoiner values = new StringJoiner(",");
        for (int v : ramp.encode()) values.add(Integer.toString(v));
        return values.toString();
    }

    static ColorRamp unpack(String token) {
        if (token == null || token.length() > 40) throw new IllegalArgumentException("ramp size");
        String[] parts = token.split(",",-1);
        if (parts.length < 6 || parts.length > 2+ColorRamp.MAX*2) throw new IllegalArgumentException("ramp count");
        int[] row = new int[parts.length];
        for (int i=0;i<row.length;i++) row[i] = Integer.parseInt(parts[i]);
        ColorRamp ramp = ColorRamp.decode(row);
        if (!pack(ramp).equals(token)) throw new IllegalArgumentException("noncanonical ramp");
        return ramp;
    }

    private static String profile(GlassStyle style) {
        return style.photo!=null ? packPhoto(style.photo) : pack(style.ramp);
    }

    static String encode(ThemeSettings theme) {
        if (!present(theme)) return null;
        return (hasPhoto(theme) ? "2|" : "1|")+profile(theme.light)+"|"+profile(theme.dark);
    }

    // Decode both before returning. A malformed companion must not apply half of a theme.
    static ThemeSettings attach(ThemeSettings base, String encoded) {
        if (encoded == null || encoded.length()>83) throw new IllegalArgumentException("ramp data");
        String[] parts = encoded.split("\\|",-1);
        if (parts.length!=3 || present(base)) throw new IllegalArgumentException("invalid extension");
        ThemeSettings result = new ThemeSettings(base.mode,read(base.light,parts[1]),read(base.dark,parts[2]),base.press);
        if (!encoded.equals(encode(result))) throw new IllegalArgumentException("ramp version");
        return result;
    }

    private static GlassStyle read(GlassStyle style, String token) {
        if (token.equals("-")) return style;
        if (token.startsWith("p:")) {
            PhotoTone photo = unpackPhoto(token);
            if (style.gradient!=GlassStyle.CUSTOM || style.hue1!=photo.startHue() || style.hue2!=photo.endHue())
                throw new IllegalArgumentException("mismatched photo colors");
            return style.withPhoto(photo);
        }
        ColorRamp ramp = unpack(token);
        if (style.gradient != GlassStyle.CUSTOM || style.hue1 != ramp.hue(0)
                || style.hue2 != ramp.hue(ramp.size()-1)) throw new IllegalArgumentException("mismatched ramp");
        return style.withRamp(ramp);
    }
}
