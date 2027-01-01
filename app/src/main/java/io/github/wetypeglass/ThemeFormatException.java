package io.github.wetypeglass;

import java.io.IOException;

/** 主题文件解析异常，用于向界面返回明确的失败原因。 */
final class ThemeFormatException extends IOException {
    enum Reason {
        INVALID_FORMAT,
        UNSUPPORTED_VERSION,
        OUT_OF_RANGE
    }

    final Reason reason;

    ThemeFormatException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    ThemeFormatException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }
}
