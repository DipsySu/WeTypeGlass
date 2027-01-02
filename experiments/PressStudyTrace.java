package io.github.wetypeglass;

/** A deterministic sequence of synthetic bubble positions, sampled at 30 Hz. */
public final class PressStudyTrace {
    public static void main(String[] args) {
        PressMotion motion = new PressMotion();
        int start = 0;
        for (int frame=0;frame<63;frame++) {
            int ms = Math.round(frame*1000f/30);
            if (motion.active()) motion.advance(ms-start);
            switch (frame) {
                case 6, 32, 40 -> { motion.down(636,651); start = ms; }
                case 29, 37 -> { motion.down(510,651); start = ms; }
                case 34, 44 -> { motion.down(762,651); start = ms; }
                case 13, 47 -> { motion.up(); start = ms; }
                case 56 -> { motion.down(636,651); start = ms; }
                case 59 -> motion.clear();
            }
            if ((frame==24 || frame==55 || frame>=59) && motion.active())
                throw new AssertionError("stale motion at "+frame);
            System.out.println(motion.x+","+motion.y+","+motion.depth+","
                    +motion.glowX+","+motion.glowY+","+motion.glow);
        }
    }
}
