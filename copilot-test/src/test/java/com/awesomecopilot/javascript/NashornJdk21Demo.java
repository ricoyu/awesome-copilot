package com.awesomecopilot.javascript;

import javax.script.ScriptEngineManager;
import javax.script.ScriptException;

public class NashornJdk21Demo {
	
	public interface Callback {
		void hello(String name);
	}
	
	public static void main(String[] args) throws ScriptException {
		ScriptEngineManager manager = new ScriptEngineManager();
		// 引擎名依旧是 nashorn
		var engine = manager.getEngineByName("nashorn");
		if (engine == null) {
			throw new RuntimeException("Nashorn engine not found，检查依赖是否拉取成功");
		}
		// 1. 基础表达式计算; Nashorn 里顶层最后一个表达式的值，自动作为 `eval()` 的返回值，不用写 return**，这是它的特点。
		String js1 = """
				var a = 100;
				var b = 200;
				a+b""";
		Object result = engine.eval(js1);
		System.out.println("计算结果：" + result);
		
		// 2. Java 传变量到 JS
		engine.put("msg", "来自JDK21的Nashorn");
		engine.eval("print(msg)");
	}
}
