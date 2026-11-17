package com.awesomecopilot.jdk17to25.v21;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * ============================================================================
 * 【Java 21 LTS】sealed + record + 新 switch 语法全景手册
 * ============================================================================
 * <p>
 * 一、新 switch 的两次跃迁(每次都给出"预览引入 → 定稿"完整沿革)
 * 1) "箭头 switch"(switch 表达式)
 * - 版本沿革: 预览引入 JDK 12(JEP 325) → 二预览 JDK 13(JEP 354)
 * → 定稿 JDK 14(JEP 361)。
 * - case 标签改用 `->`, 分支不再 fall-through, 不需要 break;
 * - switch 从"语句"升级为"表达式", 可以直接赋值/return;
 * - 块分支用 `yield` 交回结果, 支持多常量标签 `case A, B ->`。
 * 2) "模式 switch"(Pattern Matching for switch)
 * - 版本沿革: 预览引入 JDK 17(JEP 406) → 18 二预览(JEP 420)
 * → 19 三预览(JEP 427) → 20 四预览(JEP 433) → 定稿 JDK 21(JEP 441)。
 * - case 可以写类型模式 `case String s`、守卫 `when`、`case null`;
 * - 与 record 解构模式(预览引入 JDK 19/JEP 405 → 20 二预览/JEP 432
 * → 定稿 JDK 21/JEP 440)、sealed(预览引入 JDK 15/JEP 360 → 16 二预览/JEP 397
 * → 定稿 JDK 17/JEP 409)组合后, 编译器可以证明穷尽性;
 * - switch 表达式在 sealed 类型上可完全省略 default。
 * <p>
 * 二、本类覆盖的语法点(每个 @Test 对应一组)
 * 1. 箭头分支 / switch 表达式 / 多常量标签 / 无穿透
 * 2. 块分支 + yield
 * 3. 类型模式 + when 守卫 + 支配顺序(dominance)
 * 4. sealed 穷尽性: 不写 default, 新增 permit 子类型立刻编译失败
 * 5. record 解构模式: 嵌套解构、var 推断、instanceof 同样可用
 * 6. null 处理: case null / case null, default / 缺省仍然 NPE
 * 7. enum 穷尽性 + 限定枚举常量 + 常量归组
 * 8. 穷尽性差异: 经典常量 switch 语句可不穷尽; 模式 switch 语句与 switch 表达式必须穷尽
 * 9. 泛型 record 模式: 静态类型已知可写具体实参, Object 选择器只能通配
 * 10. 编译期红线速查: 混用冒号/箭头、模式穿透、支配、default 与总模式
 * <p>
 * 三、重要边界(代码里也有注释)
 * - 模式(含 record 模式、case Object o)永远不匹配 null; default 也不匹配 null;
 * 不写 case null 时, 增强 switch 遇到 null 选择器仍然抛 NPE。
 * - 有绑定变量的模式不能与其他模式合并在同一个 case 标签(见第 10 组红线);
 * Java 22+ 可用无名模式 `_` 写 `case A _, B _ ->`。
 * - sealed 穷尽性只对 final / sealed / record 的 permitted 子类型成立;
 * 若某个 permitted 子类型是 non-sealed, 编译器无法证明穷尽, 仍需 default。
 * - 原始类型模式: 预览引入 JDK 23(JEP 455) → 24 二预览(JEP 488)
 * → 25 三预览(JEP 507), 截至 JDK 25 仍未定稿, 本仓库未启用 --enable-preview。
 * <p>
 * 同主题的场景版(支付回调分发)见 v21/Java21SwitchRecordPatternsDemoTest;
 * 本类聚焦"语法本身", 两个类互补。
 * ============================================================================
 */
@DisplayName("Java 21: sealed + record + 新 switch 语法全景")
public class Java21SealedRecordSwitchSyntaxDemoTest {
	
	@TempDir
	Path tempDir;
	
	// ---------------------------------------------------------------- 领域模型
	
	enum Day {
		MON,
		TUE,
		WED,
		THU,
		FRI,
		SAT,
		SUN
	}
	
	enum Color {
		RED,
		GREEN,
		BLUE
	}
	
	enum ReturnReason {
		DAMAGED,
		WRONG_ITEM,
		NO_LONGER_NEEDED
	}
	
	/**
	 * sealed 封闭事件协议: permits 列表就是"可枚举的代数数据类型"。
	 */
	sealed interface ShipmentEvent permits Created, Dispatched, Delivered, Returned {
	}
	
	/**
	 * 嵌套 record: 用于演示 record 里的 record 一次解构到位。
	 */
	record Address(String province, String city) {
	}
	
	record Created(String orderNo, Address address) implements ShipmentEvent {
	}
	
	record Dispatched(String orderNo, String carrier, List<String> trackingNos) implements ShipmentEvent {
	}
	
	record Delivered(String orderNo, boolean signed, long timestamp) implements ShipmentEvent {
	}
	
	record Returned(String orderNo, ReturnReason reason) implements ShipmentEvent {
	}
	
	/**
	 * 表达式树: 演示嵌套解构模式的"支配顺序"。
	 */
	sealed interface Expr permits Num, Add, Neg {
	}
	
	record Num(int value) implements Expr {
	}
	
	record Add(Expr left, Expr right) implements Expr {
	}
	
	record Neg(Expr inner) implements Expr {
	}
	
	/**
	 * 泛型 record: 演示泛型 record 模式。
	 */
	record Box<T>(T value) {
	}
	
	// ========================================================================
	// 1. 箭头分支 + switch 表达式 + 多常量标签
	// ========================================================================
	
	@Test
	@DisplayName("1. 箭头分支与 switch 表达式: 无 fall-through, 常量可归组")
	void arrowSwitchExpression() {
		// 旧写法: 每个分支都要 break, 漏写就会穿透到下一个 case(经典事故)
		int oldStyle = 0;
		switch (2) {
			case 1:
				oldStyle = 10;
				break;
			case 2:
				oldStyle = 20;
				break;
			default:
				oldStyle = -1;
		}
		Assertions.assertEquals(20, oldStyle);
		
		// 新写法: 箭头分支匹配即结束, 整段 switch 可直接作为表达式赋值
		int newStyle = switch (2) {
			case 1 -> 10;
			case 2 -> 20;          // 不需要 break, 也不可能穿透
			default -> -1;
		};
		Assertions.assertEquals(20, newStyle);
		
		// 多常量标签: 多个常量共享同一个分支, 进一步消除重复
		Assertions.assertEquals("工作日", weekPart(Day.MON));
		Assertions.assertEquals("工作日", weekPart(Day.FRI));
		Assertions.assertEquals("周末", weekPart(Day.SAT));
	}
	
	/**
	 * enum 的 switch 表达式: 全部常量已覆盖, 不需要 default。
	 * enum Day { MON, TUE, WED, THU, FRI, SAT, SUN }
	 */
	private static String weekPart(Day day) {
		return switch (day) {
			case MON, TUE, WED, THU, FRI -> "工作日";
			case SAT, SUN -> "周末";
		};
	}
	
	// ========================================================================
	// 2. 块分支 + yield
	// ========================================================================
	
	@Test
	@DisplayName("2. 块分支 + yield: 一个分支写多行, 用 yield 交回结果")
	void blockArmAndYield() {
		Assertions.assertEquals("A", grade(95));
		Assertions.assertEquals("B+", grade(86));
		Assertions.assertEquals("B", grade(82));
		Assertions.assertEquals("C", grade(66));
		Assertions.assertEquals("D", grade(55));
		Assertions.assertEquals("E", grade(30));
		// 表达式外部仍可正常做参数校验(switch 表达式本身也可以 throw)
		Assertions.assertThrows(IllegalArgumentException.class, () -> grade(101));
	}
	
	/**
	 * 箭头分支的块体需要 yield 返回结果; 单表达式分支则隐式返回。
	 * 注意: 箭头分支块里不能再写 `break 值`, 返回值只有 yield 一种方式。
	 */
	private static String grade(int score) {
		if (score < 0 || score > 100) {
			throw new IllegalArgumentException("非法分数: " + score);
		}
		return switch (score / 10) {
			case 10, 9 -> "A";
			case 8 -> {
				// 块分支可以声明局部变量、写多行逻辑
				boolean nearExcellent = score >= 85;
				yield nearExcellent ? "B+" : "B";
			}
			case 7, 6 -> "C";
			default -> {
				// 0~59: 50 分以上为 D, 其余为 E
				yield score >= 50 ? "D" : "E";
			}
		};
	}
	
	// ========================================================================
	// 3. 类型模式 + when 守卫 + 支配顺序
	// ========================================================================
	
	@Test
	@DisplayName("3. 类型模式 + when 守卫: 顺序即优先级, 守卫失败继续尝试后续标签")
	void typePatternAndGuard() {
		Assertions.assertEquals("负整数:-5", classify(-5));
		Assertions.assertEquals("整数:5", classify(5));                 // 守卫失败 → 落到同类型无守卫分支
		Assertions.assertEquals("空白字符串", classify("   "));
		Assertions.assertEquals("字符串:abc", classify("abc"));
		Assertions.assertEquals("null", classify(null));
		Assertions.assertEquals("其他:Double", classify(3.14));
	}
	
	/**
	 * 选择器 Object: 分支顺序就是匹配优先级。
	 * <p>
	 * 支配规则(dominance): 同类型的无守卫分支必须排在守卫分支之后, 否则守卫分支
	 * 永远不可达, 编译报错 "this case label is dominated by a preceding case label"。
	 */
	private static String classify(Object payload) {
		return switch (payload) {
			// 守卫: 类型匹配且 when 条件为 true 才进入; 条件为 false 会继续尝试后续标签
			case Integer i when i < 0 -> "负整数:" + i;
			case Integer i -> "整数:" + i;
			case String s when s.isBlank() -> "空白字符串";
			case String s -> "字符串:" + s;
			// 模式标签永远不匹配 null(包括 case Object o), 必须显式写 case null
			case null -> "null";
			default -> "其他:" + payload.getClass().getSimpleName();
		};
	}
	
	// ========================================================================
	// 4. sealed 穷尽性: 省略 default
	// ========================================================================
	
	@Test
	@DisplayName("4. sealed 穷尽性: switch 表达式可完全省略 default, 新增子类型强制编译失败")
	void sealedExhaustiveness() {
		Assertions.assertEquals("CREATED:O-1",
				describe(new Created("O-1", new Address("浙江省", "杭州市"))));
		Assertions.assertEquals("DISPATCHED:SF",
				describe(new Dispatched("O-2", "SF", List.of("SF100", "SF101"))));
		Assertions.assertEquals("DELIVERED:SIGNED",
				describe(new Delivered("O-3", true, 0L)));
		Assertions.assertEquals("RETURNED:DAMAGED",
				describe(new Returned("O-4", ReturnReason.DAMAGED)));
		
		// 运行期也能读到密封清单 —— 序列化框架/状态机常用它做协议校验
		Assertions.assertEquals(4, ShipmentEvent.class.getPermittedSubclasses().length);
		
		// 【编译器守护】给 ShipmentEvent 的 permits 增加一个新 record 后,
		// 下面这条 switch 表达式会立刻编译失败, 所有分发点一个都跑不掉。
	}
	
	//sealed interface ShipmentEvent permits Created, Dispatched, Delivered, Returned {}
	
	/**
	 * 无 default: sealed permits 的四个 record 子类型已全部覆盖, 编译器可证明穷尽。
	 * 若其中某个 permitted 子类型是 non-sealed, 穷尽性即失效, 必须补 default。
	 */
	private static String describe(ShipmentEvent event) {
		return switch (event) {
			case Created c -> "CREATED:" + c.orderNo();
			case Dispatched d -> "DISPATCHED:" + d.carrier();
			case Delivered d -> "DELIVERED:" + (d.signed() ? "SIGNED" : "UNSIGNED");
			case Returned r -> "RETURNED:" + r.reason();
			// 无 default
		};
	}
	
	// ========================================================================
	// 5. record 解构模式: 嵌套 + var + instanceof
	// ========================================================================
	
	@Test
	@DisplayName("5. record 解构模式: 嵌套解构、var 推断, instanceof 同样可用")
	void recordDeconstruction() {
		Assertions.assertEquals("次日达:O-1/杭州市",
				route(new Created("O-1", new Address("浙江省", "杭州市"))));
		Assertions.assertEquals("标准:O-2/广东省深圳市",
				route(new Created("O-2", new Address("广东省", "深圳市"))));
		Assertions.assertEquals("逆向理赔:O-3",
				route(new Returned("O-3", ReturnReason.DAMAGED)));
		Assertions.assertEquals("逆向:O-4/NO_LONGER_NEEDED",
				route(new Returned("O-4", ReturnReason.NO_LONGER_NEEDED)));
		
		// record 模式不只在 switch 里生效, instanceof 也能直接解构
		Object payload = new Address("广东省", "深圳市");
		if (payload instanceof Address(String province, String city)) {
			Assertions.assertEquals("广东省深圳市", province + city);
		} else {
			Assertions.fail("应匹配 Address 并完成解构");
		}
	}
	
	/**
	 * sealed 封闭事件协议: permits 列表就是"可枚举的代数数据类型"。
	 */
	//sealed interface ShipmentEvent permits Created, Dispatched, Delivered, Returned {}
	
	
	/*record Created(String orderNo, Address address) implements ShipmentEvent {}
	
	record Dispatched(String orderNo, String carrier, List<String> trackingNos) implements ShipmentEvent {}
	
	record Delivered(String orderNo, boolean signed, long timestamp) implements ShipmentEvent {}
	
	record Returned(String orderNo, ReturnReason reason) implements ShipmentEvent {}*/
	/**
	 * 嵌套 record: 用于演示 record 里的 record 一次解构到位。
	 */
	//record Address(String province, String city) {}
    
    /*enum ReturnReason {
        DAMAGED,
        WRONG_ITEM,
        NO_LONGER_NEEDED
    }*/
	
	/**
	 * 嵌套解构: Created 的第二个组件本身是 record Address, 一条模式直接拿到省市。
	 * <p>
	 * 守卫分支必须写在同类型的无守卫分支之前; 两个分支的绑定变量互不干扰
	 * (每个 case 分支有自己的作用域)。
	 */
	private static String route(ShipmentEvent event) {
		return switch (event) {
			case Created(String no, Address(var province, var city))
					when "浙江省".equals(province) -> "次日达:" + no + "/" + city;
			case Created(String no, Address(var province, var city)) -> "标准:" + no + "/" + province + city;
			case Returned(String no, ReturnReason reason)
					when reason == ReturnReason.DAMAGED -> "逆向理赔:" + no;
			case Returned(String no, ReturnReason reason) -> "逆向:" + no + "/" + reason;
			case Dispatched d -> "运输中:" + d.trackingNos().size();
			case Delivered d -> "已签收";
		};
	}
	
	// ========================================================================
	// 6. 嵌套解构的支配顺序
	// ========================================================================
	
	/**
	 * 表达式树: 演示嵌套解构模式的"支配顺序"。
	 */
    /*sealed interface Expr permits Num, Add, Neg {}
    
    record Add(Expr left, Expr right) implements Expr {}
    
    record Neg(Expr inner) implements Expr {}*/
	@Test
	@DisplayName("6. 嵌套解构的支配顺序: 更具体的模式在前, 一般模式兜底")
	void nestedPatternOrdering() {
		//Assertions.assertEquals(5, eval(new Add(new Num(2), new Num(3))));
		Assertions.assertEquals(10,
				eval(
						new Add(new Num(2),
								new Add(new Num(3), new Num(5)))
				)
		);
		//Assertions.assertEquals(-9, eval(new Neg(new Add(new Num(4), new Num(5)))));
	}
	
	/**
	 * 更具体的 Add(Num, Num) 放在一般 Add(Expr, Expr) 之前:
	 * 前者只覆盖子集, 不构成支配; 后者兜底其余组合。
	 * <p>
	 * 嵌套模式里的 var 由 record 组件类型推断 —— 这里的 left/right 都是 int。
	 */
	private static int eval(Expr expr) {
		return switch (expr) {
			case Num(int value) -> value;
			case Add(Num(var left), Num(var right)) -> left + right;
			case Add(Expr left, Expr right) -> eval(left) + eval(right);
			case Neg(Expr inner) -> -eval(inner);
		};
	}
	
	// ========================================================================
	// 7. null 处理
	// ========================================================================
	
	@Test
	@DisplayName("7. null 处理: case null / case null, default / 缺省仍然 NPE")
	void nullHandling() {
		Assertions.assertEquals("NULL", nullAware(null));
		Assertions.assertEquals("X", nullAware("x"));
		Assertions.assertEquals("OTHER", nullAware("y"));
		
		Assertions.assertEquals("OK", nullOrDefault("ok"));
		Assertions.assertEquals("FALLBACK", nullOrDefault("other"));
		Assertions.assertEquals("FALLBACK", nullOrDefault(null));
		
		// 关键: 模式/常量/default 都不匹配 null; 不写 case null 时增强 switch 仍抛 NPE
		Assertions.assertThrows(NullPointerException.class, () -> {
			String payload = null;
			String ignored = switch (payload) {
				case "ok" -> "OK";
				default -> "OTHER";
			};
			System.out.println(ignored);
		});
	}
	
	/**
	 * 显式给 null 建模, 让"报文为空"从运行期事故变成必处理分支。
	 */
	private static String nullAware(String payload) {
		return switch (payload) {
			case null -> "NULL";
			case "x" -> "X";
			default -> "OTHER";
		};
	}
	
	/**
	 * `case null, default` 把 null 与 default 合并为一个分支;
	 * 合并后不能再单独写 default。null 只能与 default 合并, 不能与普通模式合并
	 * (例如 `case null, String s` 是非法语法)。
	 */
	private static String nullOrDefault(String payload) {
		return switch (payload) {
			case "ok" -> "OK";
			case null, default -> "FALLBACK";
		};
	}
	
	// ========================================================================
	// 8. enum 穷尽性 + 限定枚举常量
	// ========================================================================
	
	//enum Color {RED,GREEN,BLUE}
	
	@Test
	@DisplayName("8. enum 穷尽性: 常量全覆盖可省 default; 21 起可用限定常量")
	void enumExhaustivenessAndQualifiedConstants() {
		Assertions.assertEquals("红", colorName(Color.RED));
		Assertions.assertEquals("绿/蓝", colorName(Color.GREEN));
		Assertions.assertEquals("绿/蓝", colorName(Color.BLUE));
	}
	
	private static String colorName(Color color) {
		return switch (color) {
			// Java 21 (JEP 441) 起 case 里允许写限定枚举常量; 以前只能写裸常量 RED
			case Color.RED -> "红"; //这个注释掉就报编译错误: 'switch' expression does not cover all possible input values
			case Color.GREEN, Color.BLUE -> "绿/蓝";
			// 三个常量全覆盖 ⇒ 不需要 default
		};
	}
	
	// ========================================================================
	// 9. 语句形态 vs 表达式形态
	// ========================================================================
	
	@Test
	@DisplayName("9. 穷尽性差异: 常量语句可不穷尽; 模式语句与表达式必须穷尽")
	void statementVsExpression() throws IOException {
		// ① 经典常量 switch 语句: 允许不穷尽, 未命中的值直接跳过, default 可省
		StringBuilder audit = new StringBuilder();
		int code = 2;
		switch (code) {
			case 1 -> audit.append("one");
			case 2 -> audit.append("two");
			// 不写 default: 其他值什么都不做
		}
		Assertions.assertEquals("two", audit.toString());
		
		// ② 一旦 switch 语句用了模式标签, 语句形态也必须穷尽, 否则报错:
		//    the switch statement does not cover all possible input values
		//    switch (event) { case Created c -> ...; case Dispatched d -> ...; }
		//    必须补 default 或覆盖 ShipmentEvent 的全部 permits 子类型。
		//    编译期错误没法直接写在本类里(写了本类就编不过), 所以用 javac API 现场编译验证。
		List<Diagnostic<? extends JavaFileObject>> statementDiagnostics = compileExpectingFailure(
				"PatternSwitchStatementSnippet",
				"""
						sealed interface Event permits Created, Dispatched {}
						record Created() implements Event {}
						record Dispatched() implements Event {}
						class PatternSwitchStatementSnippet {
							void handle(Event event) {
								switch (event) {
									case Created created -> System.out.println("created");
								}
							}
						}
						""");
		Assertions.assertTrue(statementDiagnostics.stream()
						.anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR && d.getCode().contains("not.exhaustive")),
				() -> "模式 switch 语句不穷尽应编译失败, 实际诊断: " + statementDiagnostics);
		
		// ③ switch 表达式无论选择器是什么, 都必须穷尽, 否则编译失败:
		//    int code2 = switch (someObject) { case String s -> 1; };
		//    → error: the switch expression does not cover all possible input values
		List<Diagnostic<? extends JavaFileObject>> expressionDiagnostics = compileExpectingFailure(
				"SwitchExpressionSnippet",
				"""
						class SwitchExpressionSnippet {
							int classify(Object payload) {
								return switch (payload) {
									case String text -> 1;
								};
							}
						}
						""");
		Assertions.assertTrue(expressionDiagnostics.stream()
						.anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR && d.getCode().contains("not.exhaustive")),
				() -> "switch 表达式不穷尽应编译失败, 实际诊断: " + expressionDiagnostics);
	}
	
	class SwitchExpressionSnippet {
		int classify(Object payload) {
			return switch (payload) {
				case String text -> 1;
				default -> 0; // 不加default 会报错: 'switch' expression does not cover all possible input values
			};
		}
	}
	
/*	sealed interface Event permits Created, Dispatched {
	}
	
	record Created() implements Event {
	}
	
	record Dispatched() implements Event {
	}
	
	class PatternSwitchStatementSnippet {
		void handle(Event event) {
			switch (event) {
				case Created created -> System.out.println("created");
				//case Dispatched dispatched -> System.out.println("dispatched"); # 'switch' statement does not cover all possible input values
			}
		}
	}*/
	
	/**
	 * 编译期错误没法作为普通断言写在同一个编译单元里(写了本类自己就编不过),
	 * 所以把违规代码写进临时文件, 用 JDK 自带的 javac API 编译并收集诊断。
	 */
	private List<Diagnostic<? extends JavaFileObject>> compileExpectingFailure(String simpleName, String source)
			throws IOException {
		JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
		Assertions.assertNotNull(compiler, "当前 JRE 不含 javac, 无法验证编译期错误");
		
		Path snippetDir = Files.createDirectories(tempDir.resolve(simpleName));
		Path sourceFile = snippetDir.resolve(simpleName + ".java");
		Files.writeString(sourceFile, source);
		
		DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
		try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(diagnostics, null, null)) {
			Boolean compiled = compiler.getTask(null, fileManager, diagnostics, List.of("-proc:none"), null,
					fileManager.getJavaFileObjects(sourceFile)).call();
			Assertions.assertFalse(compiled, () -> "期望编译失败, 实际却编译通过:\n" + source);
		}
		return diagnostics.getDiagnostics();
	}
	
	// ========================================================================
	// 10. 泛型 record 模式
	// ========================================================================
	
	@Test
	@DisplayName("10. 泛型 record 模式: 静态类型已知可写实参, Object 选择器只能通配")
	void genericRecordPatterns() {
		Assertions.assertEquals("explicit:hi", unboxTyped(new Box<>("hi")));
		Assertions.assertEquals("inferred:42", unboxInferred(new Box<>(42)));
		Assertions.assertEquals("wild:9", unboxAny(new Box<>(9)));
		Assertions.assertEquals("null", unboxAny(null));
	}
	
	/**
	 * 泛型 record: 演示泛型 record 模式。
	 */
	//record Box<T>(T value) {}
	
	/**
	 * 选择器静态类型已经是 Box<String>, 写具体实参安全且可校验。
	 */
	private static String unboxTyped(Box<String> box) {
		return switch (box) {
			case Box<String>(var value) -> "explicit:" + value;
		};
	}
	
	/**
	 * 省略实参, 组件类型由 record 声明推断为 Integer。
	 */
	private static String unboxInferred(Box<Integer> box) {
		return switch (box) {
			case Box(var value) -> "inferred:" + value;
		};
	}
	
	/**
	 * 选择器是 Object 时, 由于泛型擦除无法在运行时校验 Box<String>,
	 * 写 `case Box<String>(...)` 会编译失败("cannot be safely cast"), 只能写通配。
	 */
	private static String unboxAny(Object payload) {
		return switch (payload) {
			case Box<?>(var value) -> "wild:" + value;
			case null -> "null";
			default -> "other";
		};
	}
	
	// ========================================================================
	// 11. 编译期红线速查(注释形式, 取消注释即编译失败)
	// ========================================================================
	
	@Test
	@DisplayName("11. 编译期红线速查: 最容易踩的 5 个语法坑")
	void compileTimeRedLines() {
		// ① 冒号标签与箭头标签不能混用: different case kinds used in the switch
		//    return switch (n) { case 1 -> 1; case 2: yield 2; default -> 0; };
		
		// ② 有绑定变量的模式不能与其他模式合并在同一个 case 标签:
		//    illegal fall-through from a pattern
		//    case A a, B b -> ...;
		//    Java 22+ 用无名模式才行: case A _, B _ -> ...
		
		// ③ 同类型的无守卫分支写在守卫分支之前, 守卫分支不可达:
		//    this case label is dominated by a preceding case label
		//    case String s -> ...; case String s when s.isEmpty() -> ...;
		
		// ④ null 只能与 default 合并, 不能与普通模式合并:
		//    case null, String s -> ...;   // 非法
		//    合法写法只有: case null -> ...; 或 case null, default -> ...;
		
		// ⑤ 总模式 case Object o 已覆盖所有引用类型, 再写 default 即被支配:
		//    case Object o -> ...; default -> ...;   // 非法
		
		// 用一条真实断言收尾, 保证本方法本身是可执行的
		Assertions.assertEquals(4, ShipmentEvent.class.getPermittedSubclasses().length);
	}
}