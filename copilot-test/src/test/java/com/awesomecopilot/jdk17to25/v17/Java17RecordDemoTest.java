package com.awesomecopilot.jdk17to25.v17;

import com.awesomecopilot.json.jackson.JacksonUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * ============================================================================
 * 【record 记录类】JEP 395 —— JDK 16 定稿, JDK 17 LTS 起成为业务开发标配
 * ============================================================================
 * 版本沿革: 预览引入 JDK 14(JEP 359) → 二预览 JDK 15(JEP 384) → 定稿 JDK 16(JEP 395)。
 * 本仓库 demo 包从 Java 17 开始编排, 因此放在 v17 下; 17 上可直接使用全部 record 能力。
 *
 * 一、record 是什么
 *   record 是语言级的"不可变数据载体"语法糖。声明一个 record 后, 编译器自动生成:
 *     1. 每个组件对应的 private final 字段;
 *     2. 规范构造器(canonical constructor), 参数顺序与组件声明一致;
 *     3. 与组件同名的访问器 —— 是 user(), 不是 getUser()(Jackson 2.12+ 已适配);
 *     4. 基于全部组件的 equals / hashCode / toString。
 *   所有 record 隐式继承 java.lang.Record, 所以不能再 extends 其他类, 但可以 implements 接口。
 *   它本质仍是 class: 允许静态字段、静态方法、实例方法、自定义构造器、紧凑构造器,
 *   也允许重写访问器与 equals/hashCode, 只是不能声明额外的实例字段(实例状态只能来自组件)。
 *
 * 二、record 的作用
 *   1. 消灭 DTO/VO 的 getter/setter/equals/hashCode/toString 样板代码;
 *   2. 用"值语义"表达不可变数据, 天然适合并发传递(注意: 只是浅不可变);
 *   3. 与 sealed + 模式匹配组合表达代数数据类型(ADT), 见 v17/Java17SealedAndInstanceOfDemoTest;
 *   4. record 解构模式: 预览引入 JDK 19(JEP 405) → 二预览 JDK 20(JEP 432)
 *      → 定稿 JDK 21(JEP 440), 见 v21/Java21SwitchRecordPatternsDemoTest。
 *
 * 三、典型生产场景(本类逐条覆盖)
 *   场景 1: REST 下单入参 DTO —— 紧凑构造器统一校验 + 集合防御性拷贝;
 *   场景 2: 金额值对象 Money —— 构造器归一化、自动 equals/hashCode、领域方法;
 *   场景 3: MQ 幂等键 —— 复合业务键直接作为 HashMap key 做重复消息过滤;
 *   场景 4: 泛型分页结果 —— record 实现接口, 访问器即接口实现;
 *   场景 5: 方法内局部 record —— 承载 stream 聚合的中间结果(销量 Top N);
 *   场景 6: 字节数组组件 —— 浅不可变的真实坑, 必须手工防御性拷贝;
 *   场景 7: JSON 序列化 —— record 作为 REST/MQ 消息体, Jackson 走规范构造器反序列化。
 *
 * 四、使用边界(生产踩坑点)
 *   - 浅不可变: 组件是 List/Map/数组时, 引用仍可能被外部修改, 需在构造器中拷贝;
 *   - 不适合 JPA 实体: Hibernate 需要无参构造 + 可变字段 + 代理, record 与之冲突;
 *   - 自动 equals 对数组只做引用比较, 内容相同的两个数组组件并不相等;
 *   - 反序列化走规范构造器, 因此构造器里的校验对入口数据同样生效 —— 这是安全优势。
 * ============================================================================
 */
@DisplayName("Java record: 不可变数据载体(JDK 16 定稿) —— 生产场景用例")
public class Java17RecordDemoTest {

    // ------------------------------------------------------------------------
    // 场景 1 领域模型: 下单入参 DTO
    // 紧凑构造器(compact constructor)不写参数列表, 参数在构造器体末尾自动赋给字段,
    // 适合集中做"入参校验 + 归一化 + 防御性拷贝"。
    // ------------------------------------------------------------------------

    record OrderItem(String skuId, int quantity, long unitPriceCents) {
        OrderItem {
            if (skuId == null || skuId.isBlank()) {
                throw new IllegalArgumentException("skuId 不能为空");
            }
            if (quantity <= 0) {
                throw new IllegalArgumentException("quantity 必须大于 0");
            }
            if (unitPriceCents < 0) {
                throw new IllegalArgumentException("unitPriceCents 不能为负");
            }
        }

        /** 小计(分): record 同样可以声明领域方法, 而不是只能当哑数据袋。 */
        long subtotalCents() {
            return Math.multiplyExact((long) quantity, unitPriceCents);
        }
    }

    record CreateOrderRequest(String userId, List<OrderItem> items, String couponCode) {
        CreateOrderRequest {
            if (userId == null || userId.isBlank()) {
                throw new IllegalArgumentException("userId 不能为空");
            }
            if (items == null || items.isEmpty()) {
                throw new IllegalArgumentException("items 不能为空");
            }
            // 防御性拷贝: 外部持有的原 List 后续怎么改, 都不会穿透到 record 内部
            items = List.copyOf(items);
            // 归一化: 空白优惠码统一为 null, 其余去空格转大写, 避免下游重复判空
            couponCode = (couponCode == null || couponCode.isBlank())
                    ? null : couponCode.trim().toUpperCase(Locale.ROOT);
        }

        long totalCents() {
            long total = 0L;
            for (OrderItem item : items) {
                total = Math.addExact(total, item.subtotalCents());
            }
            return total;
        }
    }

    @Test
    @DisplayName("场景1: 下单 DTO —— 紧凑构造器校验 + 集合防御性拷贝 + 访问器不可变")
    void orderRequestDto() {
        List<OrderItem> mutableItems = new ArrayList<>(List.of(
                new OrderItem("SKU-1", 2, 3999L),
                new OrderItem("SKU-2", 1, 12800L)));

        CreateOrderRequest request = new CreateOrderRequest("u-1001", mutableItems, " newuser ");

        Assertions.assertEquals("NEWUSER", request.couponCode());          // 归一化生效
        Assertions.assertEquals(2 * 3999L + 12800L, request.totalCents()); // 领域方法复用组件
        Assertions.assertEquals(2, request.items().size());

        // 外部继续修改原 List, record 内部不受影响 —— 说明构造时已拷贝
        mutableItems.clear();
        Assertions.assertEquals(2, request.items().size());

        // List.copyOf 返回不可变视图, 调用方无法绕过 record 偷偷塞订单项
        Assertions.assertThrows(UnsupportedOperationException.class,
                () -> request.items().add(new OrderItem("SKU-X", 1, 1L)));

        // 校验收敛在构造器: 非法数据根本无法构造出对象, 领域层无需层层判空
        Assertions.assertThrows(IllegalArgumentException.class, () -> new OrderItem(" ", 1, 100L));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new OrderItem("SKU-1", 0, 100L));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new CreateOrderRequest("u-1", List.of(), null));
    }

    // ------------------------------------------------------------------------
    // 场景 2 领域模型: 金额值对象
    // 值对象(value object)是 record 最经典的落点: 无身份、只由属性定义相等性。
    // ------------------------------------------------------------------------

    record Money(long cents, String currency) implements Comparable<Money> {
        Money {
            if (currency == null || currency.isBlank()) {
                throw new IllegalArgumentException("币种不能为空");
            }
            // 归一化: "cny"/" CNY " 都收敛成 "CNY", 从源头消灭大小写导致的重复键
            currency = currency.trim().toUpperCase(Locale.ROOT);
            if (currency.length() != 3) {
                throw new IllegalArgumentException("币种必须是 3 位字母: " + currency);
            }
        }

        /** 静态工厂: 元转分, 用 BigDecimal 避免 double 精度问题。 */
        static Money ofYuan(String yuan, String currency) {
            BigDecimal amount = new BigDecimal(yuan);
            return new Money(amount.movePointRight(2).longValueExact(), currency);
        }

        Money plus(Money other) {
            requireSameCurrency(other);
            return new Money(Math.addExact(cents, other.cents), currency);
        }

        @Override
        public int compareTo(Money other) {
            requireSameCurrency(other);
            return Long.compare(cents, other.cents);
        }

        private void requireSameCurrency(Money other) {
            if (!currency.equals(other.currency)) {
                throw new IllegalArgumentException("币种不一致: " + currency + " vs " + other.currency);
            }
        }
    }

    @Test
    @DisplayName("场景2: 金额值对象 —— 归一化 + 自动 equals/hashCode/toString + 领域方法")
    void moneyValueObject() {
        Money a = Money.ofYuan("88.50", "cny");
        Money b = new Money(8850L, "CNY");

        // 自动生成的 equals/hashCode 基于全部组件; 归一化后小写币种与标准币种相等
        Assertions.assertEquals(b, a);
        Assertions.assertEquals(b.hashCode(), a.hashCode());
        // 自动生成的 toString: 类名[组件=值, ...], 日志排查非常直观
        Assertions.assertEquals("Money[cents=8850, currency=CNY]", a.toString());

        Assertions.assertEquals(new Money(10000L, "CNY"), a.plus(new Money(1150L, "CNY")));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> a.plus(new Money(100L, "USD")));

        // 实现了 Comparable, 可直接参与金额排序(对账、风控阈值等场景)
        List<Money> amounts = new ArrayList<>(List.of(
                new Money(300L, "CNY"), new Money(100L, "CNY"), new Money(200L, "CNY")));
        Collections.sort(amounts);
        Assertions.assertEquals(List.of(
                new Money(100L, "CNY"), new Money(200L, "CNY"), new Money(300L, "CNY")), amounts);
    }

    // ------------------------------------------------------------------------
    // 场景 3 领域模型: MQ 幂等键
    // ------------------------------------------------------------------------

    record IdempotencyKey(String tenantId, String requestId) {
        IdempotencyKey {
            if (tenantId == null || tenantId.isBlank()) {
                throw new IllegalArgumentException("tenantId 不能为空");
            }
            if (requestId == null || requestId.isBlank()) {
                throw new IllegalArgumentException("requestId 不能为空");
            }
        }
    }

    @Test
    @DisplayName("场景3: MQ 幂等键 —— 自动 equals/hashCode 让 record 直接做 Map key")
    void idempotencyKeyAsMapKey() {
        // 消费端常见做法: 已处理消息登记表, 用复合业务键判重
        Map<IdempotencyKey, String> processed = new HashMap<>();
        IdempotencyKey key = new IdempotencyKey("tenant-a", "msg-9001");

        Assertions.assertNull(processed.putIfAbsent(key, "TRADE-001"));

        // 消息重投时构造出的是"值相等"的新对象, HashMap 能正确命中同一个 key
        String previous = processed.putIfAbsent(
                new IdempotencyKey("tenant-a", "msg-9001"), "TRADE-999");
        Assertions.assertEquals("TRADE-001", previous);
        Assertions.assertEquals(1, processed.size());

        // 不同租户的相同 requestId 互不干扰 —— 复合键的隔离性由组件共同决定
        processed.putIfAbsent(new IdempotencyKey("tenant-b", "msg-9001"), "TRADE-002");
        Assertions.assertEquals(2, processed.size());
    }

    // ------------------------------------------------------------------------
    // 场景 4 领域模型: 泛型分页结果 + 接口实现
    // record 可以实现接口, 同名访问器天然就是接口方法的实现, 无需再写样板委托。
    // ------------------------------------------------------------------------

    interface PageView<T> {
        List<T> data();

        long total();

        int pageNo();

        int pageSize();

        default long totalPages() {
            return pageSize() == 0 ? 0 : (total() + pageSize() - 1) / pageSize();
        }

        default boolean hasNext() {
            return (long) pageNo() * pageSize() < total();
        }
    }

    record PageResult<T>(List<T> data, long total, int pageNo, int pageSize) implements PageView<T> {
        PageResult {
            data = List.copyOf(data);
            if (total < 0) {
                throw new IllegalArgumentException("total 不能为负");
            }
            if (pageNo < 1) {
                throw new IllegalArgumentException("pageNo 从 1 开始");
            }
            if (pageSize < 1) {
                throw new IllegalArgumentException("pageSize 必须为正数");
            }
        }
    }

    @Test
    @DisplayName("场景4: 泛型分页结果 —— record 实现接口, 默认方法复用访问器")
    void pagedResult() {
        List<String> allOrders = List.of("O-1", "O-2", "O-3", "O-4", "O-5");

        PageResult<String> page1 = new PageResult<>(allOrders.subList(0, 2), allOrders.size(), 1, 2);
        Assertions.assertEquals(List.of("O-1", "O-2"), page1.data());
        Assertions.assertTrue(page1.hasNext());
        Assertions.assertEquals(3, page1.totalPages());

        PageResult<String> lastPage = new PageResult<>(allOrders.subList(4, 5), allOrders.size(), 3, 2);
        Assertions.assertFalse(lastPage.hasNext());

        // 分页数据同样在构造时做了 List.copyOf, 调用方无法篡改结果集
        Assertions.assertThrows(UnsupportedOperationException.class, () -> page1.data().add("O-X"));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new PageResult<>(allOrders, allOrders.size(), 0, 2));
    }

    // ------------------------------------------------------------------------
    // 场景 5: 方法内的局部 record —— stream 聚合的中间结果
    // 局部 record 的作用域仅限方法内, 用来替代 Map.Entry 或临时内部类, 可读性更高。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("场景5: 局部 record —— 承载 stream 聚合结果, 输出销量 Top N")
    void localRecordForAggregation() {
        record OrderLine(String skuId, int quantity, long unitPriceCents) {
            long revenueCents() {
                return Math.multiplyExact((long) quantity, unitPriceCents);
            }
        }

        record SkuSales(String skuId, long quantity, long revenueCents) {
        }

        List<OrderLine> lines = List.of(
                new OrderLine("SKU-A", 2, 3999L),
                new OrderLine("SKU-B", 1, 12900L),
                new OrderLine("SKU-A", 3, 3999L),
                new OrderLine("SKU-C", 5, 1999L),
                new OrderLine("SKU-B", 2, 12900L));

        // 按 SKU 分组后聚合成 SkuSales, 再按销售额倒序取 Top N
        Map<String, List<OrderLine>> grouped = lines.stream()
                .collect(Collectors.groupingBy(OrderLine::skuId));

        List<SkuSales> ranking = grouped.entrySet().stream()
                .map(entry -> new SkuSales(
                        entry.getKey(),
                        entry.getValue().stream().mapToLong(OrderLine::quantity).sum(),
                        entry.getValue().stream().mapToLong(OrderLine::revenueCents).sum()))
                .sorted(Comparator.comparingLong(SkuSales::revenueCents).reversed())
                .limit(2)
                .toList();

        Assertions.assertEquals(List.of(
                new SkuSales("SKU-B", 3, 38700L),
                new SkuSales("SKU-A", 5, 19995L)), ranking);
    }

    // ------------------------------------------------------------------------
    // 场景 6 领域模型: 字节数组组件
    // record 的"不可变"是浅不可变: 数组/集合本身仍可变, 必须手工防御。
    // ------------------------------------------------------------------------

    record TokenPayload(String userId, byte[] signature) {
        TokenPayload {
            if (userId == null || userId.isBlank()) {
                throw new IllegalArgumentException("userId 不能为空");
            }
            // 入参拷贝: 防止构造后外部继续持有并修改数组
            signature = signature.clone();
        }

        /** 重写访问器: 出参也拷贝, 防止调用方拿到内部数组引用后原地篡改。 */
        @Override
        public byte[] signature() {
            return signature.clone();
        }
    }

    @Test
    @DisplayName("场景6: 字节数组组件 —— 浅不可变的坑, 构造器与访问器都要防御性拷贝")
    void arrayComponentDefensiveCopy() {
        byte[] rawSignature = {0x01, 0x02, 0x03};
        TokenPayload payload = new TokenPayload("u-1001", rawSignature);

        // 构造后修改原数组, record 内部不受影响
        rawSignature[0] = 0x7F;
        Assertions.assertArrayEquals(new byte[]{0x01, 0x02, 0x03}, payload.signature());

        // 从访问器拿到的也是副本, 修改它不会污染 record
        byte[] leaked = payload.signature();
        leaked[0] = 0x7F;
        Assertions.assertArrayEquals(new byte[]{0x01, 0x02, 0x03}, payload.signature());

        // 【重要】自动生成的 equals 对数组组件只做引用比较(Objects.equals),
        // 因此内容相同的两个数组构造出的 record 并不相等; 需要自定义 equals 或改用 List<Byte>。
        Assertions.assertNotEquals(
                new TokenPayload("u-1001", new byte[]{0x01, 0x02, 0x03}), payload);
    }

    // ------------------------------------------------------------------------
    // 场景 7 领域模型: REST / MQ 消息体
    // Jackson 2.12+ 原生支持 record, 反序列化通过规范构造器完成, 组件名校验同时生效。
    // ------------------------------------------------------------------------

    record OrderCreatedEvent(String eventId, String orderNo, long amountCents, List<String> tags) {
        OrderCreatedEvent {
            tags = tags == null ? List.of() : List.copyOf(tags);
        }
    }

    @Test
    @DisplayName("场景7: JSON 序列化 —— record 作为 REST/MQ 消息体, Jackson 原生支持")
    void jacksonRoundTrip() {
        OrderCreatedEvent event = new OrderCreatedEvent(
                "evt-20261114-001", "O-20261114-001", 12345L, List.of("NEW", "VIP"));

        String json = JacksonUtils.toJson(event);
        Assertions.assertTrue(json.contains("\"orderNo\""));
        Assertions.assertTrue(json.contains("O-20261114-001"));

        // 反序列化会调用规范构造器: 组件名即 JSON 字段名, tags 的防御性拷贝也重新执行
        OrderCreatedEvent restored = JacksonUtils.toObject(json, OrderCreatedEvent.class);
        Assertions.assertEquals(event, restored);
    }

    // ------------------------------------------------------------------------
    // 附注:
    //   - JDK 16 的 record 只是"数据载体", 解构/穷尽分发需要 JDK 21 的 record pattern;
    //     同一领域模型在模式匹配中的完整用法见 v21/Java21SwitchRecordPatternsDemoTest。
    //   - 若 DTO 需要可变性、继承或 JPA 映射, 不要强行用 record, 传统 class + Lombok 更合适。
    // ------------------------------------------------------------------------
}