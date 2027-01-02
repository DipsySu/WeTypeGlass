package io.github.wetypeglass;

/** 退格键吃豆人图标姿态状态机，所有时间戳均为本机毫秒时钟。 */
final class BackspaceMotion {
    static final int TAP = 218, HOLD = 392, REPEAT = 238;
    private static final int TURN = 86, UP_BITE = 190, HOME = 106;
    private enum State { REST, FORWARD, UP, RETURN }
    private State state = State.REST;
    private boolean down;
    private long start, homeAt;
    private float oldTurn, oldJaw, oldTravel, oldGone;

    // 零姿态对应静止图标，travel 为图标局部单位位移。
    float jaw, turn, travel, gone;

    boolean pressed(boolean value, long now) {
        if (value == down) return false;
        down = value;
        if (value) {
            state = State.FORWARD;
            start = now;
        } else if (state == State.UP) {
            // 快速上滑松手时至少保留半次抬头张嘴可见。
            homeAt = Math.max(now,start+TURN+UP_BITE/2);
        } else if (state == State.FORWARD && now-start >= HOLD) {
            // 连删松手后立刻停止循环并回归静止态。
            settle(now);
        }
        return true;
    }

    boolean selected(boolean value, long now) {
        if (!down) return false;
        if (value && state != State.UP) {
            remember();
            state = State.UP;
            start = now;
            return true;
        }
        if (!value && state == State.UP) {
            // 按住滑回原位后不再恢复连删，直接回位。
            settle(now);
            return true;
        }
        return false;
    }

    private void remember() {
        oldTurn = turn;
        oldJaw = jaw;
        // 吞入圆点后让下一颗从外侧重新出现。
        oldTravel = gone == 1f ? -2.5f : travel;
        oldGone = gone;
    }

    private void settle(long now) {
        remember();
        start = now;
        state = State.RETURN;
    }

    // 返回负值表示休眠，跳过连删前的等待间隔并让静止抬头态零帧耗。
    int advance(long now) {
        long age = Math.max(0,now-start);
        switch (state) {
            case FORWARD -> {
                turn = 0f;
                if (age < TAP) chew(age/(float)TAP);
                else if (!down) { clear(); return -1; }
                else if (age < HOLD) {
                    jaw = travel = gone = 0f;
                    return (int)(HOLD-age);
                } else chew(((age-HOLD)%REPEAT)/(float)REPEAT);
            }
            case UP -> {
                float swing = smooth(age/(float)TURN);
                turn = oldTurn+(1f-oldTurn)*swing;
                if (age < TURN) recover(1f-swing);
                else chew(Math.min(1f,(age-TURN)/(float)UP_BITE));
                if (!down && now >= homeAt) {
                    turn *= 1f-smooth((now-homeAt)/(float)HOME);
                    if (now-homeAt >= HOME) { clear(); return -1; }
                } else if (down && age >= TURN+UP_BITE) return -1;
            }
            case RETURN -> {
                float rest = 1f-smooth(age/(float)HOME);
                turn = oldTurn*rest;
                recover(rest);
                if (age >= HOME) { state = State.REST; return -1; }
            }
            case REST -> { return -1; }
        }
        return 0;
    }

    private void recover(float amount) {
        jaw = oldJaw*amount;
        travel = oldTravel*amount;
        gone = oldGone*amount;
    }

    private void chew(float t) {
        // 圆点在闭嘴前进入口中，张口后再从左侧补入新圆点。
        jaw = smooth((t-.075f)/.335f)*(1f-smooth((t-.53f)/.41f));
        gone = smooth((t-.115f)/.195f)*(1f-smooth((t-.59f)/.36f));
        travel = t < .5f ? 19f*smooth(t/.38f) : -2.5f*gone;
    }

    private static float smooth(float x) {
        x = Math.max(0f,Math.min(1f,x));
        return x*x*(3f-2f*x);
    }

    boolean visible() { return jaw != 0f || turn != 0f || travel != 0f || gone != 0f; }

    void clear() {
        state = State.REST;
        down = false;
        start = homeAt = 0;
        jaw = turn = travel = gone = 0f;
        oldTurn = oldJaw = oldTravel = oldGone = 0f;
    }
}
