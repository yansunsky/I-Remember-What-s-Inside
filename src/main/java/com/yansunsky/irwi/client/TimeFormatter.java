package com.yansunsky.irwi.client;

import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.TimeUnit;

/** 把关闭时刻格式化成「3 小时前（12-10 21:04）」。 */
public final class TimeFormatter {
    private static final DateTimeFormatter ABSOLUTE = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final DateTimeFormatter ABSOLUTE_WITH_YEAR = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private TimeFormatter() {
    }

    /** 生成完整的显示文本。 */
    public static Component describe(long closedAtMillis, long nowMillis) {
        String relative = relative(nowMillis - closedAtMillis);
        ZonedDateTime time = ZonedDateTime.ofInstant(
                Instant.ofEpochMilli(closedAtMillis), ZoneId.systemDefault());
        boolean sameYear = time.getYear() == ZonedDateTime.now().getYear();
        String absolute = (sameYear ? ABSOLUTE : ABSOLUTE_WITH_YEAR).format(time);
        return Component.translatable("irwi.panel.time", relative, absolute);
    }

    /** 相对时间；超过一年就只说日期，不再说「X 年前」。 */
    public static String relative(long elapsedMillis) {
        long millis = Math.max(0, elapsedMillis);
        long minutes = TimeUnit.MILLISECONDS.toMinutes(millis);
        if (minutes < 1) {
            return Component.translatable("irwi.time.just_now").getString();
        }
        if (minutes < 60) {
            return Component.translatable("irwi.time.minutes", minutes).getString();
        }
        long hours = TimeUnit.MINUTES.toHours(minutes);
        if (hours < 24) {
            return Component.translatable("irwi.time.hours", hours).getString();
        }
        long days = TimeUnit.HOURS.toDays(hours);
        if (days < 30) {
            return Component.translatable("irwi.time.days", days).getString();
        }
        long months = days / 30;
        if (months < 12) {
            return Component.translatable("irwi.time.months", months).getString();
        }
        return Component.translatable("irwi.time.long_ago").getString();
    }
}
