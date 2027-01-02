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
        face.moveTo(-44,-41);
        face.cubicTo(-45,-53,-45,-76,-38,-79);
        face.quadTo(-33,-82,-14,-65);
        face.quadTo(0,-69,14,-65);
        face.quadTo(33,-82,38,-79);
        face.cubicTo(44,-77,46,-54,44,-42);
        face.cubicTo(58,-12,31,-6,0,-6);
        face.cubicTo(-31,-6,-57,-12,-44,-41);
        face.close();
        patch.moveTo(-44,-41);
        patch.cubicTo(-45,-53,-45,-76,-38,-79);
        patch.quadTo(-33,-82,-14,-65);
        patch.quadTo(-7,-67,5,-67);
        patch.cubicTo(11,-52,-2,-44,-9,-37);
        patch.cubicTo(-21,-26,-34,-31,-47,-26);
        patch.quadTo(-48,-34,-44,-41);
        patch.close();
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

    private float size, perch, rise;

    void draw(Canvas c, CatMotion m, boolean light, boolean tucked, float rowExtra) {
        // Leave room for the rotated ears (88 units including the outline) along the
        // entire jump. A shortened key row brings the legends closer to the header.
        perch = (tucked ? 21f : 16f) + Math.min(0f, rowExtra * .5f);
        float ceiling = tucked ? 167f : 139f;
        float height = tucked ? 4f : 14f;
        size = Math.min(tucked ? .80f : .92f, (CatMotion.Y + perch - ceiling - height) / 88f);
        rise = height * Math.min(1f, m.lift / 17f);
        float stretch = Math.min(1f - m.squash, (CatMotion.Y + perch - ceiling - rise) / (88f * size));
        int save = c.save();
        c.translate(m.perchX, CatMotion.Y);
        float floor = 1f - .017f*Math.min(19f, m.lift);
        oval(c,0,5+perch,51*floor*size,6*size,light ? 0x302a1826 : 0x5021151e);
        int body = c.save();
        c.translate(m.lean,perch-rise);
        c.scale(size,size);
        c.scale(1f + m.squash*.6f, stretch);
        tail(c,m.tail);
        oval(c,0,-14,37,17,INK);
        oval(c,0,-15,34,15,GINGER);
        c.restoreToCount(body);

        arm(c,m,m.left,-1);
        arm(c,m,m.right,1);
        int head = c.save();
        c.translate(m.lean,perch-rise);
        c.scale(size,size);
        c.scale(1f + m.squash*.6f, stretch);
        c.rotate(5f*m.look,0,-27);
        head(c,m);
        c.restoreToCount(head);
        mitten(c,m,m.left,-1);
        mitten(c,m,m.right,1);
        c.restoreToCount(save);
    }

    private void tail(Canvas c,float wave) {
        int save = c.save();
        c.rotate(11f*wave,32,-10);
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
        stroke(c,face,RIM,7.5f);
        fill(c,face,FUR);
        fill(c,patch,GINGER);
        line.rewind();
        line.moveTo(15,-65);
        line.quadTo(34,-81,38,-78); line.quadTo(44,-74,44,-45);
        line.quadTo(26,-44,15,-65);
        fill(c,line,0xff735557);
        stroke(c,face,INK,3.8f);
        segment(c,-17,-63,-14,-56,TABBY,5);
        segment(c,-7,-64,-5,-59,TABBY,4);
        for (int side=-1;side<=1;side+=2) {
            int save=c.save();
            c.scale(side,1);
            line.rewind();
            line.moveTo(26,-62); line.quadTo(34,-71,36,-70);
            line.quadTo(39,-66,38,-53); line.close();
            fill(c,line,PINK);
            oval(c,30,-25,7,3.8f,0xffffb6a6);
            segment(c,39,-30,51,-33,INK,2.4f);
            segment(c,40,-25,50,-22,INK,2.4f);
            float x=19f+side*m.look*3.5f;
            if (m.blink>.77f) {
                line.rewind();
                line.moveTo(x-5,-34); line.quadTo(x,-29,x+5,-34);
                stroke(c,line,INK,3.5f);
            } else {
                float open=1f-.9f*m.blink;
                oval(c,x,-35,5.6f,7.6f*open,INK);
                oval(c,x-1.5f*side,-37.8f,1.9f,2f*open,RIM);
            }
            c.restoreToCount(save);
        }
        line.rewind();
        line.moveTo(-8,-25); line.quadTo(-5,-19,0,-26); line.quadTo(5,-19,8,-25);
        stroke(c,line,INK,2.8f);
        oval(c,0,-29,3.6f,2.7f,0xff9b4c46);
        segment(c,-15,-7,15,-7,INK,8);
        segment(c,-14,-7,14,-7,0xff36bdad,4);
        oval(c,0,-2,6.5f,6.5f,INK);
        oval(c,0,-2,4,4,0xffffd258);
    }

    private void arm(Canvas c,CatMotion m,CatMotion.Paw p,int side) {
        float amount=p.stretch;
        if (amount<=0f) return;
        float x0=m.lean+side*26f*size, y0=perch-13f*size-rise;
        float x1=p.x + (m.lean+p.home*(size-1))*(1f-amount);
        float y1=p.y + (perch-rise)*(1f-amount) + 8f*amount;
        float[] via=p.guides;
        float x=via[0], y=via[1];
        line.rewind();
        line.moveTo(x0,y0);
        float bow=Math.min(24f,Math.abs(x-x0)*.20f);
        line.cubicTo(x0+(x-x0)*.35f,y0-bow,x,y0-bow,x,y);
        for (int i=2;i<6;i+=2) {
            float next=via[i], below=via[i+1], bend=(below-y)*.44f;
            if (bend>0) line.cubicTo(x,y+bend,next,below-bend,next,below);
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

    private void mitten(Canvas c,CatMotion m,CatMotion.Paw p,int side) {
        int save=c.save();
        float tucked=1f-p.stretch;
        c.translate(p.x+(m.lean+p.home*(size-1))*tucked,p.y+(perch-rise)*tucked+8f*p.stretch);
        if (p.hit>0f) {
            spark(c,26,-12,p.hit);
            spark(c,-24,-17,p.hit*.76f);
            spark(c,20,18,p.hit*.65f);
        }
        float size=.92f*(this.size*tucked+p.stretch)+p.stretch*.28f+p.hit*.15f;
        c.scale(size,size);
        c.rotate(side*(9f+16f*p.stretch));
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
