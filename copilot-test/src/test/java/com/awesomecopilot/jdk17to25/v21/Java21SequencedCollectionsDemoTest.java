package com.awesomecopilot.jdk17to25.v21;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SequencedCollection;
import java.util.SequencedMap;
import java.util.SequencedSet;
import java.util.TreeMap;

/**
 * ============================================================================
 * 【Java 21 (LTS)】JEP 431 Sequenced Collections —— 迟到 20 年的接口补全
 * ============================================================================
 * 版本沿革: 无预览阶段, JDK 21 直接定稿(JEP 431); 三个接口自 21 起随 java.base 提供。
 *
 * 痛点史: 集合框架里"有确定顺序"的族系一直缺一等公民接口 ——
 *   List 有 get(0)/get(size-1), Deque 有 getFirst/getLast, LinkedHashSet 只有
 *   iterator().next(), TreeSet 只有 NavigableSet 的 first/last, Map 更是一片混乱
 *   (想要"最后一个 key"只能遍历或复制)。47 个实现类、N 种方言。
 *
 * 21 统一为三个接口:
 *   SequencedCollection<E>: addFirst/addLast/getFirst/getLast/removeFirst/removeLast/reversed()
 *   SequencedSet<E> extends Set + SequencedCollection: 追加 reversed() 返回 SequencedSet 视图(注: 本环境 SequencedSet 无 first()/last(), 统一用 getFirst()/getLast())
 *   SequencedMap<K,V>: putFirst/putLast/firstEntry/lastEntry/pollFirst/pollLast/
 *                      sequencedKeySet/sequencedValues/sequencedEntrySet/reversed()
 *   List/Set/Map 家族同时被"重新接缝"(List.of、ArrayList、CopyOnWriteArrayList、
 *   LinkedHashSet、TreeSet、ArrayDeque、LinkedHashMap、Hashtable 等全部实现)。
 *
 * 生产场景:
 *   1. 商品详情页"最近浏览足迹"(LRU, 队首恒为最新) —— LinkedHashSet 一把梭,
 *      此前要先 new ArrayList<>(set) 再 reverse 的模板代码全部消失。
 *   2. 事件时间线截取头尾 N 条 —— Deque/TreeMap 的 firstEntry/pollLast 直取。
 *   3. 会话缓存 LinkedHashMap 的"淘汰最旧"从 entrySet.iterator().remove() 黑魔法
 *      变成 pollFirstEntry 一行。
 *   4. 反向遍历支撑"最近优先"扫描: 统一用 reversed() 视图取反序流。
 *
 * 注意: reversed() 返回的是**反向视图**(修改双向可见), 遍历为迭代器
 * 弱一致性; "取反序再流式"是推荐姿势, 不必再手工复制反转。
 * ============================================================================
 */
@DisplayName("Java 21: 序列集合 —— LRU 足迹 / 时间线 / 会话缓存三件套")
public class Java21SequencedCollectionsDemoTest {

    // ------------------------------------------------------------------------
    // 场景 1: 最近浏览足迹(LRU): 队首恒为"最近", addFirst 兼具去重+置顶
    // 版本: 无预览阶段, JDK 21 定稿(JEP 431)。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("LinkedHashSet 实现 SequencedSet: 足迹 LRU 不再有模板代码")
    void recentlyViewedLru() {
        SequencedSet<String> footprint = new LinkedHashSet<>();
        footprint.addFirst("sku-1001");
        footprint.addFirst("sku-2002");
        footprint.addFirst("sku-1001");              // 重复访问: 既有元素被移动到队首(去重+置顶)

        Assertions.assertEquals(2, footprint.size());
        Assertions.assertEquals("sku-1001", footprint.getFirst());   // 21 前: 只能 iterator().next()
        Assertions.assertEquals("sku-2002", footprint.getLast());    // 21 前: 需要复制成 List 再反转!

        // "展示最近 5 条"从 8 行降为链式 1 行
        List<String> head5 = footprint.reversed().stream().limit(5).toList();
        Assertions.assertEquals(List.of("sku-2002", "sku-1001"), List.copyOf(head5)); // reversed: 旧→新
    }

    // ------------------------------------------------------------------------
    // 场景 2: 订单操作时间线: Deque 头尾直取 + 反向视图
    // 版本: 无预览阶段, JDK 21 定稿(JEP 431)。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("ArrayDeque/ArrayList 统一进入 SequencedCollection 接口族")
    void orderTimeline() {
        Deque<String> timeline = new ArrayDeque<>();
        timeline.addFirst("风控审核通过");               // 新事件插队首
        timeline.addFirst("支付成功");
        timeline.addFirst("商家发货");
        timeline.addLast("下单");                        // 最早事件在队尾

        Assertions.assertEquals("商家发货", timeline.getFirst());
        Assertions.assertEquals("下单", timeline.getLast());        // 21 前 Deque 叫 peekFirst/peekLast,
        // 语义还不同(空集合返回 null vs 抛异常) —— 如今全家族统一 getFirst/getLast 抛 NoSuchElementException

        // 列表也能统一处理: 任何 SequencedCollection 写一套泛型代码
        Assertions.assertEquals("下单", firstOf(List.of("下单", "支付")).getFirst());
        Assertions.assertEquals("B", lastOf(new ArrayList<>(List.of("A", "B"))));

        // reversed() 是视图(21 里 List 的叫 reversed(), Set/Deque 同名): 修改双向可见
        List<String> desc = new ArrayList<>(List.of("1", "2", "3"));
        SequencedCollection<String> view = ((ArrayList<String>) desc).reversed();
        view.addFirst("4");                              // 等价于 desc.addLast("4")
        Assertions.assertEquals(List.of("1", "2", "3", "4"), desc);
    }

    private static <E> SequencedCollection<E> firstOf(SequencedCollection<E> c) { return c; }
    private static <E> E lastOf(SequencedCollection<E> c) { return c.getLast(); }

    // ------------------------------------------------------------------------
    // 场景 3: 会话缓存 LinkedHashMap: 淘汰最旧 = pollFirstEntry, 反查 = reversed().entrySet()
    // 版本: 无预览阶段, JDK 21 定稿(JEP 431)。
    // ------------------------------------------------------------------------

    @Test
    @DisplayName("SequencedMap: 插入序即淘汰序, 一行 LRU 淘汰")
    void sessionCacheLruEviction() {
        SequencedMap<String, Long> sessions = new LinkedHashMap<>();   // 21 起 LinkedHashMap 实现 SequencedMap
        sessions.put("u-1001", System.currentTimeMillis());
        sessions.put("u-1002", System.currentTimeMillis());
        sessions.putFirst("u-9999", 0L);                 // 把某会话强行放到"最旧"位(等待淘汰)

        Assertions.assertEquals("u-9999", sessions.firstEntry().getKey());   // 21 前: 只能 iterator().next()
        Map.Entry<String, Long> evicted = sessions.pollFirstEntry();         // 淘汰 + 摘除一步到位
        Assertions.assertEquals("u-9999", evicted.getKey());

        // "最近登录的 2 个用户": 反向 entry 流, 无需先反转 Map
        List<String> recent = sessions.reversed().entrySet().stream()
                .limit(2).map(Map.Entry::getKey).toList();
        Assertions.assertEquals(List.of("u-1002", "u-1001"), recent);

        // lastEntry/putLast 语义与插入序一致
        Assertions.assertEquals("u-1002", sessions.lastEntry().getKey());
    }

    @Test
    @DisplayName("TreeMap 加入 SequencedMap 族: 有序 Map 的头尾操作统一")
    void treeMapAsSequencedMap() {
        SequencedMap<Integer, String> scoreRank = new TreeMap<>();
        scoreRank.put(90, "A");
        scoreRank.put(59, "D");
        scoreRank.put(75, "C");

        Assertions.assertEquals(59, scoreRank.firstEntry().getKey());
        Assertions.assertEquals(90, scoreRank.lastEntry().getKey());   // 21 前取"最后一个 key"要 lastKey()
        // reversed().keySet() 视图支撑"从高分到低分"扫描
        List<Integer> highFirst = scoreRank.reversed().keySet().stream().toList();
        Assertions.assertEquals(List.of(90, 75, 59), highFirst);
    }
}