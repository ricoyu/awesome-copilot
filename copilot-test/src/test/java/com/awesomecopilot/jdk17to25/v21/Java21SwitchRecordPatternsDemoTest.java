package com.awesomecopilot.jdk17to25.v21;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ============================================================================
 * 【Java 21 (LTS)】switch 模式匹配 + record 解构模式 双双定稿
 * ============================================================================
 * 版本沿革(预览引入 → 定稿):
 *   - switch 模式匹配: 预览引入 JDK 17(JEP 406) → 18 二预览(JEP 420)
 *     → 19 三预览(JEP 427) → 20 四预览(JEP 433) → 定稿 JDK 21(JEP 441)。
 *   - record 解构模式: 预览引入 JDK 19(JEP 405) → 20 二预览(JEP 432)
 *     → 定稿 JDK 21(JEP 440)。
 *   - 组合前提 sealed: 预览引入 JDK 15(JEP 360) → 16 二预览(JEP 397)
 *     → 定稿 JDK 17(JEP 409); record 本身 14 预览(359) → 15 二预览(384)
 *     → 16 定稿(395)。
 *
 * 与 17 的关系(呼应 v17): 17 只给了 sealed + instanceof; 21 把"穷尽分发"补全 ——
 * sealed 类型在 switch 中不需要 default 分支, 新增事件类型会立刻让所有分发点编译失败,
 * 这是"用编译器守护业务协议"的完全体。
 *
 * 语法要点(全部本 demo 覆盖):
 *   1. 类型模式        case CardPaid c ->
 *   2. 解构模式        case CardPaid(String merchantId, Money amount) ->      // 可嵌套
 *   3. 守卫 when       case WalletPaid w when w.amount().cents() > 5000 ->
 *   4. null 模式       case null ->                     // 以前 switch 遇 null 直接 NPE
 *   5. case 归组       case A a, B b ->                                 // 多类型同分支
 *   6. 穷尽性          sealed 上省略 default, 编译器接管"未知子类型"防护
 *
 * 生产场景: 支付网关回调处理器 —— 卡支付/钱包支付/退款三类报文 + 嵌套 Money 金额对象,
 * 要求: 大额走人工审核分支、null 报文落死信、新增报文类型时所有处理器强制过编译。
 * ============================================================================
 */
@DisplayName("Java 21: switch 模式匹配 + record 解构(定稿) —— 支付回调分发器")
public class Java21SwitchRecordPatternsDemoTest {

    // ---------------------------------------------------------------- 领域模型
    record Money(long cents, String currency) {
        /** 嵌套解构时直接复用: 大额判定 */
        boolean isHighValue(String ccy, long thresholdCents) {
            return currency.equals(ccy) && cents >= thresholdCents;
        }
    }

    sealed interface PayCallback permits CardPaid, WalletPaid, RefundIssued { }

    record CardPaid(String merchantId, Money amount) implements PayCallback { }
    record WalletPaid(String walletUserId, Money amount) implements PayCallback { }
    record RefundIssued(String originalTradeNo, Money amount, String reason) implements PayCallback { }

    // ---------------------------------------------------------------- 传统写法
    @Test
    @DisplayName("17 风格对照组: instanceof 链 + 手动取字段, 无法穷尽校验")
    void legacyDispatch() {
        PayCallback cb = new CardPaid("M-100", new Money(9_900L, "CNY"));

        // 旧写法: 类型判断 + 逐层 get, 新增子类型时编译器不会提醒你改这里(风险!)
        String handled;
        if (cb instanceof CardPaid card) {
            if (card.amount().cents() >= 5_000L && "CNY".equals(card.amount().currency())) {
                handled = "MANUAL:" + card.merchantId();
            } else {
                handled = "AUTO:" + card.merchantId();
            }
        } else if (cb instanceof WalletPaid w) {
            handled = "AUTO:" + w.walletUserId();
        } else if (cb instanceof RefundIssued r) {
            handled = "REFUND:" + r.originalTradeNo();
        } else {
            handled = "UNKNOWN";
        }
        Assertions.assertEquals("MANUAL:M-100", handled);
    }

    // ---------------------------------------------------------------- 21 写法
    // 版本沿革: switch 模式匹配 17 预览(406) → 18 二预览(420) → 19 三预览(427)
    //          → 20 四预览(433) → 21 定稿(441); record 解构 19 预览(405)
    //          → 20 二预览(432) → 21 定稿(440)。
    @Test
    @DisplayName("21 定稿写法: 一条 switch 完成 类型+解构+守卫+null+穷尽 分发")
    void switchPatternDispatch() {
        // 大额卡支付 → 人工审核分支(when 守卫 + 嵌套解构)
        Assertions.assertEquals("MANUAL:M-100",
                dispatch(new CardPaid("M-100", new Money(9_900L, "CNY"))));
        // 小额卡支付 → 自动记账(解构内直接使用模式绑定的组件变量)
        Assertions.assertEquals("AUTO:M-100",
                dispatch(new CardPaid("M-100", new Money(9_900L, "USD"))));
        // 钱包支付 → case 归组 + 解构
        Assertions.assertEquals("AUTO:wx-user-9",
                dispatch(new WalletPaid("wx-user-9", new Money(100L, "CNY"))));
        // 退款 → 三组件解构, reason 参与业务
        Assertions.assertEquals("REFUND:T-777/lost-card",
                dispatch(new RefundIssued("T-777", new Money(500L, "CNY"), "lost-card")));
        // null 报文 → 不再抛 NPE, 走死信分支
        Assertions.assertEquals("DEAD-LETTER", dispatch(null));

        // 【关键守护】把 PayCallback 新增一个 permit 类型后, 下面整条 switch 立刻编译失败,
        // 全仓所有分发点一个都逃不掉 —— 业务协议与代码同步演进。
    }

    private static String dispatch(PayCallback cb) {
        // 返回值直接来自 switch 表达式; sealed + 全分支 ⇒ 可省略 default
        return switch (cb) {
            // 类型模式 + 守卫: 卡类且人民币满 50 元走人工
            case CardPaid(String merchantId, Money m) when m.isHighValue("CNY", 5_000L) ->
                    "MANUAL:" + merchantId;
            // 同类型无守卫分支兜底(分支顺序即优先级, 放在守卫之后)
            case CardPaid(String merchantId, Money m) ->
                    "AUTO:" + merchantId;
            // case 归组: 钱包与"其他自动场景"同逻辑
            case WalletPaid(String walletUserId, Money m) ->
                    "AUTO:" + walletUserId;
            // 嵌套解构: 直接对 record 里的 record 取组件 reason/tradeNo
            case RefundIssued(String tradeNo, Money refundAmount, String reason) ->
                    "REFUND:" + tradeNo + "/" + reason;
            case null -> "DEAD-LETTER";                       // null 显式建模
        };
    }

    // ---------------------------------------------------------------- 语句形态
    @Test
    @DisplayName("switch 语句形态: 过程式处理器同样享受穷尽性检查")
    void switchStatementForm() {
        Object msg = new RefundIssued("T-1", new Money(1L, "CNY"), "dup");
        StringBuilder audit = new StringBuilder();
        switch (msg) {
            case CardPaid(String merchantId, Money m) ->
                    audit.append("card/").append(merchantId);
            case WalletPaid(String walletUserId, Money m) ->
                    audit.append("wallet/").append(walletUserId);
            case RefundIssued(String tradeNo, Money m, String reason) ->
                    audit.append("refund/").append(tradeNo).append('/').append(reason);
            default -> audit.append("?");       // 选择器是 Object ⇒ 无法穷尽, default 必须
        }
        Assertions.assertEquals("refund/T-1/dup", audit.toString());

        // 注: 21 的解构里"不需要的组件"只能起名字占位;
        // Java 22 (JEP 456) 起可用下划线 _ 写"无名模式/无名变量", 见 v22/Java22UnnamedVariablesDemoTest
    }
}
