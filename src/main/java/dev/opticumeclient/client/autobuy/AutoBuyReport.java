package dev.opticumeclient.client.autobuy;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AutoBuyReport {
    private static long lastPurchaseTime = 0L;
    private static long lastPurchaseAmount = 0L;
    private static long lastSaleTime = 0L;
    private static long lastSaleAmount = 0L;

    private AutoBuyReport() {
    }

    public static synchronized void recordPurchase(long amount) {
        if (amount <= 0L) return;
        long now = System.currentTimeMillis();
        if (now - lastPurchaseTime < 2500L && lastPurchaseAmount == amount) {
            return;
        }
        lastPurchaseTime = now;
        lastPurchaseAmount = amount;
        AutoBuyConfig.cfg().addSpent(amount);
    }

    public static synchronized void recordSale(long amount) {
        if (amount <= 0L) return;
        long now = System.currentTimeMillis();
        if (now - lastSaleTime < 2000L && lastSaleAmount == amount) {
            return;
        }
        lastSaleTime = now;
        lastSaleAmount = amount;
        AutoBuyConfig.cfg().addEarned(amount);
    }

    private static final String NUM_EXPR = "([0-9]+(?:[\\s\\u00A0.,][0-9]{3})*(?:[.,][0-9]+)?|[0-9]+(?:[.,][0-9]+)?)";
    private static final String SUFFIX_EXPR = "(?:\\s*(кк|kk|млн|тыс|k|к|m|м)(?!\\p{L}))?";
    private static final Pattern P_ZA = Pattern.compile("(?iu)за\\s*" + NUM_EXPR + SUFFIX_EXPR);
    private static final Pattern P_SIGN = Pattern.compile(
            "(?iu)(?:\\$|€|₽)\\s*" + NUM_EXPR + SUFFIX_EXPR + "|" + NUM_EXPR + SUFFIX_EXPR + "\\s*(?:\\$|монет|руб)"
    );

    public static Long parseSalePrice(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) return null;
        String clean = rawMessage.replaceAll("§[0-9a-fk-orA-FK-OR]", "").trim();
        String lower = clean.toLowerCase(Locale.ROOT);

        boolean isSale = lower.contains("купил у вас")
                || lower.contains("купила у вас")
                || lower.contains("у вас купили")
                || lower.contains("у вас купил")
                || lower.contains("приобрел у вас")
                || lower.contains("приобрела у вас")
                || lower.contains("успешно продали")
                || lower.contains("успешно продан")
                || (lower.contains("предмет") && lower.contains("куплен"));
        if (!isSale) return null;

        return extractPriceFromClean(clean);
    }

    public static Long parseBuyPrice(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) return null;
        String clean = rawMessage.replaceAll("§[0-9a-fk-orA-FK-OR]", "").trim();
        String lower = clean.toLowerCase(Locale.ROOT);

        boolean isBuy = lower.contains("вы успешно приобрели")
                || lower.contains("вы успешно купили")
                || lower.contains("вы купили")
                || lower.contains("успешная покупка")
                || (lower.contains("куплено") && lower.contains("autobuy"));
        if (!isBuy) return null;

        return extractPriceFromClean(clean);
    }

    private static Long extractPriceFromClean(String clean) {
        Matcher mZa = P_ZA.matcher(clean);
        if (mZa.find()) {
            Long val = parseMoneyString(mZa.group(1), mZa.group(2));
            if (val != null && val > 0L) return val;
        }

        Matcher mSign = P_SIGN.matcher(clean);
        if (mSign.find()) {
            String num = mSign.group(1) != null ? mSign.group(1) : mSign.group(3);
            String suf = mSign.group(1) != null ? mSign.group(2) : mSign.group(4);
            Long val = parseMoneyString(num, suf);
            if (val != null && val > 0L) return val;
        }
        return null;
    }

    public static Long parseMoneyString(String numStr, String context) {
        if (numStr == null || numStr.isBlank()) return null;
        String s = numStr.replaceAll("[^0-9.,]+", "").trim();
        if (s.isEmpty()) return null;

        long multiplier = 1L;
        if (context != null && !context.isBlank()) {
            String ctxLower = context.trim().toLowerCase(Locale.ROOT);
            if (ctxLower.equals("кк") || ctxLower.equals("kk") || ctxLower.equals("млн")
                    || ctxLower.equals("m") || ctxLower.equals("м")) {
                multiplier = 1_000_000L;
            } else if (ctxLower.equals("тыс") || ctxLower.equals("k") || ctxLower.equals("к")) {
                multiplier = 1_000L;
            }
        }

        try {
            if (multiplier > 1L) {
                String normalized;
                int lastDot = s.lastIndexOf('.');
                int lastComma = s.lastIndexOf(',');
                int lastSep = Math.max(lastDot, lastComma);
                if (lastSep >= 0) {
                    String afterSep = s.substring(lastSep + 1);
                    long sepCount = s.chars().filter(ch -> ch == '.' || ch == ',').count();
                    if (afterSep.length() <= 2 || (sepCount == 1 && afterSep.length() != 3)) {
                        String intPart = s.substring(0, lastSep).replace(".", "").replace(",", "");
                        normalized = intPart + "." + afterSep;
                    } else {
                        normalized = s.replace(".", "").replace(",", "");
                    }
                } else {
                    normalized = s;
                }
                return Math.round(Double.parseDouble(normalized) * multiplier);
            }
            s = s.replaceAll("[.,]\\d{1,2}$", "").replaceAll("\\D", "");
            if (s.isEmpty()) return null;
            return Long.parseLong(s);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String formatMoney(long amount) {
        long abs = Math.abs(amount);
        String sign = amount < 0 ? "-" : "";
        if (abs >= 1_000_000_000L) {
            return sign + String.format(Locale.ROOT, "%.2fB$", abs / 1_000_000_000.0);
        } else if (abs >= 10_000_000L) {
            return sign + String.format(Locale.ROOT, "%.1fM$", abs / 1_000_000.0);
        } else if (abs >= 1_000_000L) {
            return sign + String.format(Locale.ROOT, "%.2fM$", abs / 1_000_000.0);
        } else if (abs >= 1000L) {
            return sign + String.format(Locale.ROOT, "%,d$", abs).replace(',', ' ');
        } else {
            return sign + abs + "$";
        }
    }

    /**
     * Parses a user-entered item price supporting suffixes {@code k/к/тыс} and {@code m/м/kk/кк/млн}.
     * Plain numbers without suffix are treated literally in dollars (unlike AutoPay's million shorthand).
     */
    public static Long parseItemPriceInput(String str) {
        if (str == null || str.isBlank()) {
            return null;
        }
        String clean = str.replace("\"", "").replace("'", "").replace("$", "")
                .trim().toLowerCase(Locale.ROOT);
        if (clean.isEmpty()) {
            return null;
        }
        long multiplier = 1L;
        if (clean.endsWith("kk") || clean.endsWith("кк") || clean.endsWith("млн")
                || clean.endsWith("m") || clean.endsWith("м")) {
            multiplier = 1_000_000L;
            clean = clean.replaceAll("[a-zа-я]", "");
        } else if (clean.endsWith("k") || clean.endsWith("к") || clean.endsWith("тыс")) {
            multiplier = 1_000L;
            clean = clean.replaceAll("[a-zа-я]", "");
        }
        clean = clean.replace(',', '.').replaceAll("[\\s\\u00A0_]", "");
        if (clean.isEmpty()) {
            return null;
        }
        try {
            double val = Double.parseDouble(clean);
            if (!Double.isFinite(val) || val < 0.0) {
                return null;
            }
            long result = Math.round(val * multiplier);
            return Math.max(0L, Math.min(100_000_000_000L, result));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
