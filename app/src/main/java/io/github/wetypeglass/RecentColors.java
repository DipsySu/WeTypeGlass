package io.github.wetypeglass;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/** Small, profile-local palette history. The theme format and IME never see it. */
final class RecentColors {
    private RecentColors() {}
    static final int LIMIT = 4;

    // A preset never carries the editor's two dormant custom hues.
    record Pick(int id, int first, int second, ColorRamp ramp, PhotoTone photo) {
        Pick(int id, int first, int second) { this(id,first,second,null,null); }
        Pick(int id, int first, int second, ColorRamp ramp) { this(id,first,second,ramp,null); }

        Pick {
            if (id < 0 || id > GlassStyle.MAX_GRADIENT) throw new IllegalArgumentException("palette");
            if (photo!=null && (ramp!=null || id!=GlassStyle.CUSTOM || first!=photo.startHue() || second!=photo.endHue()))
                throw new IllegalArgumentException("photo endpoints");
            if (ramp != null && (id != GlassStyle.CUSTOM || first != ramp.hue(0) || second != ramp.hue(ramp.size()-1)))
                throw new IllegalArgumentException("endpoints");
            if (id != GlassStyle.CUSTOM) {
                first = second = 0;
            } else if (first < 0 || second < 0 || first >= 360 || second >= 360) {
                throw new IllegalArgumentException("hue");
            }
        }

        static Pick from(GlassStyle s) { return new Pick(s.gradient,s.hue1,s.hue2,s.ramp,s.photo); }

        void select(StudioState state) {
            GlassStyle s = state.current();
            if (photo != null || ramp != null) {
                state.update(photo!=null ? s.withPhoto(photo) : s.withRamp(ramp));
                state.revealSelection();
            } else if (id == GlassStyle.CUSTOM) state.gradient(id,first,second);
            else state.gradient(id,s.hue1,s.hue2);
        }

        String encode() {
            if (photo != null) return ThemeRamps.packPhoto(photo);
            if (ramp != null) return "m:"+ThemeRamps.pack(ramp);
            return id == GlassStyle.CUSTOM ? id+","+first+","+second : Integer.toString(id);
        }
    }

    static List<Pick> read(String stored) {
        List<Pick> result = new ArrayList<>(LIMIT);
        if (stored == null || stored.length() > (stored.contains("m:") || stored.contains("p:") ? 175 : 64)) return result;
        for (String token : stored.split("/")) {
            String[] fields = token.split(",",-1);
            try {
                Pick pick;
                if (token.startsWith("p:")) {
                    PhotoTone photo=ThemeRamps.unpackPhoto(token);
                    pick = new Pick(GlassStyle.CUSTOM,photo.startHue(),photo.endHue(),null,photo);
                } else if (token.startsWith("m:")) {
                    ColorRamp ramp = ThemeRamps.unpack(token.substring(2));
                    pick = new Pick(GlassStyle.CUSTOM,ramp.hue(0),ramp.hue(ramp.size()-1),ramp);
                } else {
                    int id = Integer.parseInt(fields[0]);
                    if (fields.length != (id == GlassStyle.CUSTOM ? 3 : 1)) continue;
                    pick = fields.length == 1 ? new Pick(id,0,0)
                            : new Pick(id,Integer.parseInt(fields[1]),Integer.parseInt(fields[2]));
                }
                if (!result.contains(pick)) result.add(pick);
                if (result.size() == LIMIT) break;
            } catch (IllegalArgumentException ignored) { /* Skip just the damaged entry. */ }
        }
        return result;
    }

    static String remember(String stored, GlassStyle selected) {
        Pick latest = Pick.from(selected);
        StringJoiner out = new StringJoiner("/");
        out.add(latest.encode());
        int size = 1;
        for (Pick pick : read(stored)) {
            if (pick.equals(latest)) continue;
            out.add(pick.encode());
            if (++size == LIMIT) break;
        }
        return out.toString();
    }
}
