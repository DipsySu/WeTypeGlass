package io.github.wetypeglass;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;

/** A small calico drawn above the finished glass, never into the sampled keyboard texture. */
final class KeyCat {
    private static final int INK = 0xff493338, FUR = 0xfffff7e8, RIM = 0xfffffbee;
    private static final int GINGER = 0xffffac55, TABBY = 0xffda6a35, PINK = 0xffff9493;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path();
    private final Path marking = new Path();
    private final PathMeasure foreleg = new PathMeasure();
    private final Path face = new Path();
    private final Path patch = new Path();
    private final Path paw = new Path();
    private final Path star = new Path();

    KeyCat() {
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paw.moveTo(-15,-1);
        paw.cubicTo(-15,-14,-6,-15,-3,-12);
        paw.quadTo(3,-18,8,-11);
        paw.cubicTo(16,-12,20,6,10,10);
        paw.cubicTo(0,15,-16,12,-15,-1);
        paw.close();
        star.moveTo(0,-9);
        star.quadTo(1,-1,7,0); star.quadTo(1,1,0,9);
        star.quadTo(-1,1,-7,0); star.quadTo(-1,-1,0,-9);
        star.close();
    }

    private float size, feet, bodyX, air, heading, tailSide, padScale;

    private static float ledge(CatLayout layout, int row, float extra, float tuck) {
        return layout.rise(row,extra) + (row == 0 ? 16f+5f*tuck : 5f) + Math.min(0f,extra*.5f);
    }

    void draw(Canvas c, CatMotion m, boolean light, float tuck, float rowExtra) {
        CatRoute trip = m.route;
        float ground = ledge(m.layout,0,rowExtra,tuck);
        float a = ledge(m.layout,trip.from.row,rowExtra,tuck);
        float b = ledge(m.layout,trip.to.row,rowExtra,tuck);
        float upper = 139f + 28f*tuck;
        float headroom = 14f - tuck*10f;
        float lowerSpace = CatMotion.Y + ledge(m.layout,1,rowExtra,tuck) - m.layout.centerY(0,rowExtra) - 32f;
        float lowerRise = Math.min(29f,lowerSpace*.27f);
        float apex = Math.min(trip.from.row,trip.to.row) == 0 ? headroom : lowerRise;
        // Choose the apex above the higher of two roofs. Even a long drop starts
        // with a little kick upwards, while a climb crests before the landing.
        float k = (float) (Math.sqrt(apex) + Math.sqrt(apex+Math.abs(b-a)));
        air = trip.air;
        heading = Math.signum(trip.to.x-trip.from.x);
        float platform = a + (b-a)*trip.progress;
        feet = platform - .25f*k*k*air;
        float below = CatRoute.smooth((feet-ground)/108f);
        float topSize = (CatMotion.Y+ground-upper-headroom)/92f;
        float lowerSize = Math.min(.93f,lowerSpace/92f);
        size = topSize + (lowerSize-topSize)*below;
        padScale = 1f + Math.min(rowExtra,0f)*.006f;
        float bounce = m.lift-17f*air;
        feet += 4f*m.duck - Math.min(9f,bounce)*(1f-.70f*tuck*(1f-below));
        float ceiling = upper;
        if (trip.from.row == trip.to.row && trip.from.row > 0)
            ceiling = m.layout.centerY(trip.to.row-1,rowExtra)+32f;
        float squash = m.squash + .22f*m.duck;
        float stretch = Math.min(1f-squash,(CatMotion.Y+feet-ceiling)/(92f*size));
        bodyX = m.lean + heading*(5f*air-4f*trip.windup+3f*trip.impact);
        float edge = CatRoute.smooth((m.perchX-1080f)/105f);
        tailSide = 1f-2f*CatRoute.smooth((trip.gaze+.04f)/.5f);
        tailSide += (1f-tailSide)*CatRoute.smooth((174f-m.perchX)/92f);
        tailSide += (-1f-tailSide)*edge;

        int save = c.save();
        c.translate(m.perchX,CatMotion.Y);
        // The shadow remains on the key. It does not float across the letters.
        float weight = 1f-air;
        float shadowX = (trip.progress < .5f ? trip.from.x : trip.to.x) - m.perchX;
        float shadowY = trip.progress < .5f ? a : b;
        int shade = Math.round((light ? 52f : 84f)*weight*weight);
        oval(c,shadowX,shadowY+5f,(42+11*weight)*size,6*size,(shade<<24)|0x281829);
        int body = c.save();
        c.translate(bodyX,feet);
        c.scale(size*(1f+.52f*squash),size*stretch);
        tail(c,m.tail);
        oval(c,0,-14,37,17,INK);
        oval(c,0,-15,34,15,GINGER);
        c.restoreToCount(body);

        arm(c,m.left,-1);
        arm(c,m.right,1);
        int head = c.save();
        c.translate(bodyX,feet);
        c.scale(size*(1f+.45f*squash),size*stretch);
        c.translate(4f*m.look,0f);
        c.rotate(m.roll,0,-21);
        head(c,m);
        c.restoreToCount(head);
        mitten(c,m.left,-1);
        mitten(c,m.right,1);
        c.restoreToCount(save);
    }

    private void tail(Canvas c,float wave) {
        int save = c.save();
        c.scale(tailSide,1f);
        c.rotate(12f*wave - air*13f,32,-10);
        line.rewind();
        line.moveTo(23,-10);
        line.cubicTo(56,-3,72,-10,69,-25);
        line.cubicTo(67,-33,58,-34,58,-27);
        stroke(c,line,RIM,21);
        stroke(c,line,INK,17);
        stroke(c,line,GINGER,11);
        segment(c,51,-13,53,-5,TABBY,4);
        segment(c,61,-17,66,-11,TABBY,4);
        segment(c,62,-30,58,-27,FUR,9);
        c.restoreToCount(save);
    }

    private void head(Canvas c,CatMotion m) {
        // The far ear folds, the muzzle travels over the nearer cheek, and the
        // eyes lead the turn. Keep the two coat markings on their original sides.
        float yaw = m.look, nod = m.pitch;
        float fold = 5f*air + 4f*m.route.windup;
        float l = -79f + fold + 7f*Math.max(0,-yaw);
        float r = -79f + fold + 7f*Math.max(0,yaw);
        float lx = -38f-5f*yaw*air, rx = 38f-5f*yaw*air;
        face.rewind();
        face.moveTo(-44,-41);
        face.cubicTo(-45,-53,lx-7,l+3,lx,l);
        face.quadTo(lx+5,l-3,-14,-65);
        face.quadTo(0,-69,14,-65);
        face.quadTo(rx-5,r-3,rx,r);
        face.cubicTo(rx+7,r+3,46,-54,44,-42);
        face.cubicTo(58,-12,31,-6,0,-6);
        face.cubicTo(-31,-6,-57,-12,-44,-41);
        face.close();
        patch.rewind();
        patch.moveTo(-44,-41);
        patch.cubicTo(-45,-53,lx-7,l+3,lx,l);
        patch.quadTo(lx+5,l-3,-14,-65);
        patch.quadTo(-7,-67,5+4*yaw,-67);
        patch.cubicTo(11+5*yaw,-52,-2+6*yaw,-44,-9+7*yaw,-37+3*nod);
        patch.cubicTo(-21+5*yaw,-26+3*nod,-34,-31,-47,-26);
        patch.close();
        stroke(c,face,RIM,7.5f);
        fill(c,face,FUR);
        fill(c,patch,GINGER);
        line.rewind();
        line.moveTo(14,-65);
        line.quadTo(rx-5,r-3,rx,r);
        line.cubicTo(rx+7,r+3,46,-54,44,-42);
        line.quadTo(26+4*yaw,-44,14,-65);
        fill(c,line,0xff735557);
        stroke(c,face,INK,3.8f);
        segment(c,-17+4*yaw,-63,-14+5*yaw,-56,TABBY,5);
        segment(c,-7+4*yaw,-64,-5+5*yaw,-59,TABBY,4);
        for (int side=-1;side<=1;side+=2) {
            int save=c.save();
            c.scale(side,1);
            float far=side*yaw;
            float ear=side==1 ? r : l;
            float tip=side==1 ? rx : -lx;
            line.rewind();
            line.moveTo(26,-62); line.quadTo(tip-4,ear+7,tip,ear+10);
            line.quadTo(41,-60,38,-53); line.close();
            fill(c,line,PINK);
            float cheek = 30f + 5.5f*far;
            oval(c,cheek,-25+3*nod,7-1.6f*far,3.8f,0xffffb6a6);
            segment(c,cheek+9,-30+3*nod,51+3*far,-33+5*nod,INK,2.4f);
            segment(c,cheek+10,-25+3*nod,50+3*far,-22+4*nod,INK,2.4f);
            float x=19f+far*10f;
            float y=-35f+5f*nod;
            if (m.blink>.82f) {
                line.rewind();
                line.moveTo(x-5,y); line.quadTo(x,y+5,x+5,y);
                stroke(c,line,INK,3.5f);
            } else {
                float open=1f-.90f*m.blink;
                oval(c,x,y,5.6f-1.3f*far,7.6f*open,INK);
                oval(c,x-1.5f*side,y-2.8f*open,1.9f,2f*open,RIM);
            }
            c.restoreToCount(save);
        }
        int muzzle = c.save();
        c.translate(12f*yaw,5f*nod);
        line.rewind();
        line.moveTo(-8,-25); line.quadTo(-5,-19,0,-26); line.quadTo(5,-19,8,-25);
        stroke(c,line,INK,2.8f);
        oval(c,0,-29,3.6f,2.7f,0xff9b4c46);
        c.restoreToCount(muzzle);
        segment(c,-15,-7,15,-7,INK,8);
        segment(c,-14,-7,14,-7,0xff36bdad,4);
        oval(c,0,-2,6.5f,6.5f,INK);
        oval(c,0,-2,4,4,0xffffd258);
    }

    private float pawX(CatMotion.Paw p,int side) {
        float lead = heading*air*(side == heading ? 9f : 4f);
        return p.x + (bodyX+lead+p.home*(size-1f))*(1f-p.stretch);
    }

    private float pawY(CatMotion.Paw p,int side) {
        float tuck = air*(side == heading ? -8f : 3f);
        return p.y + (feet+tuck)*(1f-p.stretch) + 12f*p.stretch;
    }

    private void arm(Canvas c,CatMotion.Paw p,int side) {
        float amount=p.stretch;
        if (amount<=0f) return;
        float x0=bodyX+side*26f*size, y0=feet-13f*size;
        float x1=pawX(p,side), y1=pawY(p,side);
        float[] via=p.guides;
        float offset=feet*(1f-amount);
        float x=via[0], y=via[1]+offset;
        line.rewind();
        line.moveTo(x0,y0);
        float bow=Math.min(y<y0 ? 11f : 24f,Math.abs(x-x0)*.20f);
        line.cubicTo(x0+(x-x0)*.35f,y0-bow,x,y0-bow,x,y);
        for (int i=2;i<6;i+=2) {
            float next=via[i], below=via[i+1]+offset, bend=(below-y)*.44f;
            if (bend!=0f) line.cubicTo(x,y+bend,next,below-bend,next,below);
            x=next;
            y=below;
        }
        line.cubicTo(x,y+(y1-y)*.83f,x,y1,x1,y1);
        stroke(c,line,0x39392728,24);
        stroke(c,line,INK,20);
        stroke(c,line,GINGER,14);
        stroke(c,line,0xffffc87b,7);
        // The white sock and tabby rings follow the wrist, even on a curved reach.
        if (amount > .4f) {
            foreleg.setPath(line, false);
            float length = foreleg.getLength();
            paint.setStrokeCap(Paint.Cap.BUTT);
            band(c,length,0,31,FUR);
            band(c,length,38,44,TABBY);
            band(c,length,51,55,TABBY);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }
    }

    private void band(Canvas c,float length,float start,float end,int color) {
        marking.rewind();
        if (foreleg.getSegment(Math.max(0f,length-end),length-start,marking,true))
            stroke(c,marking,color,14);
    }

    private void mitten(Canvas c,CatMotion.Paw p,int side) {
        int save=c.save();
        float tucked=1f-p.stretch;
        c.translate(pawX(p,side),pawY(p,side));
        if (p.hit>0f) {
            spark(c,29,-9,p.hit);
            spark(c,-29,-11,p.hit*.76f);
            spark(c,22,15,p.hit*.65f);
        }
        float size=.92f*this.size*tucked + (p.stretch*1.20f+p.hit*.15f)*padScale;
        c.scale(size,size);
        c.rotate(side*(9f+16f*p.stretch)+heading*air*12f*tucked);
        stroke(c,paw,RIM,5f);
        fill(c,paw,FUR);
        stroke(c,paw,INK,3f);
        if (p.stretch>.35f) {
            oval(c,0,3,6,4.6f,PINK);
            oval(c,-8,-3,2.5f,3,PINK);
            oval(c,-1,-7,2.6f,3,PINK);
            oval(c,7,-5,2.5f,3,PINK);
        } else {
            segment(c,-5,6,-5,10,0xffa76e55,1.8f);
            segment(c,3,6,3,10,0xffa76e55,1.8f);
        }
        c.restoreToCount(save);
    }

    private void spark(Canvas c,float x,float y,float amount) {
        int save=c.save();
        c.translate(x,y);
        c.scale(amount,amount);
        stroke(c,star,0xffa96330,2f);
        fill(c,star,0xffffe079);
        c.restoreToCount(save);
    }

    private void oval(Canvas c,float x,float y,float w,float h,int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawOval(x-w,y-h,x+w,y+h,paint);
    }

    private void segment(Canvas c,float x0,float y0,float x1,float y1,int color,float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        paint.setStrokeWidth(width);
        c.drawLine(x0,y0,x1,y1,paint);
    }

    private void stroke(Canvas c,Path path,int color,float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        paint.setStrokeWidth(width);
        c.drawPath(path,paint);
    }

    private void fill(Canvas c,Path path,int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawPath(path,paint);
    }
}
