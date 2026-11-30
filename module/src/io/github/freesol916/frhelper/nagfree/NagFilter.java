package io.github.freesol916.frhelper.nagfree;

import java.util.regex.Pattern;

/**
 * 弹窗判定规则。
 *
 * 判定顺序：类名特征 → 强文案特征 → （弱文案 + 行动号召）组合。
 * 弱特征必须与行动号召词同时出现才拦，避免误伤正常功能页（例如词库详情里的「会员」字样）。
 */
public final class NagFilter {

    private NagFilter() {
    }

    /** 类名里出现这些片段基本就是推广/广告容器。 */
    private static final Pattern CLASS_AD =
            Pattern.compile("(?i).*(promo|promotion|advert|ads?dialog|interstitial|activityads|splashad|viprecall|renew|upsell).*");

    /** 强特征：出现任意一条即认定为推广弹窗。 */
    private static final String[] STRONG = {
            "开通VIP", "开通会员", "开通超级会员", "开通专业版", "升级会员", "订阅会员",
            "VIP会员", "会员权益", "查看VIP权益", "立即续费", "续费会员",
            "您已试用", "试用已结束", "试用已到期", "试用到期",
            "该功能购买后开通", "不会有弹窗打扰", "延长2周", "免费试用结束",
            "限时特惠", "首月特惠", "新用户专享", "会员专享优惠", "开通即享",
            "解锁全部功能", "解锁高级功能",
    };

    /** 弱特征：单看不足以判定。 */
    private static final String[] WEAK = {
            "会员", "VIP", "订阅", "续费", "特惠", "限时", "优惠", "折扣", "年卡", "月卡",
    };

    /** 行动号召：弱特征必须搭配其中之一。 */
    private static final String[] CTA = {
            "开通", "购买", "订阅", "续费", "立即", "查看", "延长", "升级", "解锁", "抢购", "领取",
    };

    /** 类名命中即拦。 */
    public static boolean isPromoClass(String className) {
        return className != null && CLASS_AD.matcher(className).matches();
    }

    /**
     * @param className 弹窗实现类名
     * @param text      弹窗内可见文案（已拼接）
     */
    public static boolean shouldBlock(String className, String text) {
        if (isPromoClass(className)) {
            return true;
        }
        if (text == null || text.length() == 0) {
            return false;
        }
        for (String s : STRONG) {
            if (text.contains(s)) {
                return true;
            }
        }
        boolean weak = false;
        for (String s : WEAK) {
            if (text.contains(s)) {
                weak = true;
                break;
            }
        }
        if (!weak) {
            return false;
        }
        for (String s : CTA) {
            if (text.contains(s)) {
                return true;
            }
        }
        return false;
    }

    /** 只记录不拦截的推广 Activity 类名判定。 */
    public static boolean isPromoActivity(String className) {
        return isPromoClass(className);
    }
}
