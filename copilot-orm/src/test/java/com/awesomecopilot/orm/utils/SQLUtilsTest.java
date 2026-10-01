package com.awesomecopilot.orm.utils;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.DisplayName;
import org.slf4j.LoggerFactory;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import static com.awesomecopilot.orm.utils.SQLUtils.build;
import static com.awesomecopilot.orm.utils.SQLUtils.generateCountSql;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class SQLUtilsTest {

	@Test
	@Order(1)
	public void test1() {
		long begin = System.currentTimeMillis();
		for (int i = 0; i < 1000; i++) {
			String sql1 = "select * from sys_menu name='rico'";
			//System.out.println("sql1原始 " + sql1); // 输出: select * from sys_menu WHERE name='rico'
			//System.out.println("sql1    " + build(sql1)); // 输出: select * from sys_menu WHERE name='rico'
			String finalSql = build(sql1);
			assertEquals("select * from sys_menu where name='rico'", build(sql1));
			System.out.print("\n=============================\n");
		}
		long end = System.currentTimeMillis();
		System.out.println("耗时：" + (end - begin) + "ms");
	}

	@Test
	@Order(2)
	public void test2() {
		String sql2 = "select * from sys_menu where and name='rico'";
		System.out.println("sql2原始 " + sql2); // 输出: select * from sys_menu WHERE name='rico'
		System.out.println("sql2    " + build(sql2)); // 输出: select * from sys_menu WHERE name='rico'
		assertEquals("select * from sys_menu where name='rico'", build(sql2));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(3)
	public void test3() {
		String sql3 = "select * from sys_menu where name='rico' type=1";
		System.out.println("sql3原始 " + sql3); // 输出: select * from sys_menu WHERE name='rico' AND type=1
		System.out.println("sql3    " + build(sql3)); // 输出: select * from sys_menu WHERE name='rico' AND type=1
		assertEquals("select * from sys_menu where name='rico' and type=1", build(sql3));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(4)
	public void test4() {
		// 额外测试：多条件
		String sql4 = "select * from sys_menu name='rico' type=1 status=active";
		System.out.println("sql4原始 " + sql4); // 输出: select * from sys_menu WHERE name='rico' AND type=1 AND
		// status=active
		System.out.println("sql4    " + build(sql4)); // 输出: select * from sys_menu WHERE name='rico' AND type=1 AND
		// status=active
		assertEquals("select * from sys_menu where name='rico' and type=1 and status=active", build(sql4));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(5)
	public void test5() {
		String sql5 = "select * from sys_menu where and name='rico' and and type=1";
		System.out.println("sql5原始 " + sql5); // 输出: select * from sys_menu WHERE name='rico' AND type=1
		System.out.println("sql5    " + build(sql5)); // 输出: select * from sys_menu WHERE name='rico' AND type=1
		assertEquals("select * from sys_menu where name='rico' and type=1", build(sql5));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(6)
	public void test6() {
		String sql6 = "select * from sys_menu where id IN (select id from sys_user name='rico') type=1";
		System.out.println("sql6原始 " + sql6);
		System.out.println("sql6    " + build(sql6));
		assertEquals("select * from sys_menu where id in (select id from sys_user where name='rico') and type=1",
				build(sql6));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(7)
	public void test7() {
		String sql7 = "select * from sys_menu where type in (0, 1) order by menu_id asc, order_num asc";
		System.out.println("sql7原始 " + sql7);
		System.out.println("sql7    " + build(sql7));
		assertEquals("select * from sys_menu where type in (0, 1) order by menu_id asc, order_num asc",
				build(sql7));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(8)
	public void test8() {
		String sql8 =
				"select * from sys_menu name=:name type=:type parent_id = (select menu_id from sys_menu where " +
						"name=:parentName)";
		System.out.println("sql8原始 " + sql8);
		System.out.println("sql8    " + build(sql8));
		assertEquals("select * from sys_menu where name=:name and type=:type and parent_id = (select menu_id from " +
						"sys_menu where name=:parentName)",
				build(sql8));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(9)
	public void test9() {
		// 测试用例 9：大小写混乱 + 多余 and + 缺失 where
		String sql9 = "SELECT * FROM sys_menu WHERE AND name = 'rico' AND AND type=1 AND";
		System.out.println("sql9原始 " + sql9);
		System.out.println("sql9    " + build(sql9));
		assertEquals("select * from sys_menu where name = 'rico' and type=1", build(sql9));
		System.out.print("\n=============================\n");

	}

	@Test
	@Order(10)
	public void test10() {
		// 测试用例 10：完全没有 where，只有条件堆在一起
		String sql10 = "select * from sys_menu name='rico' age>18 is_deleted=0";
		System.out.println("sql10原始 " + sql10);
		System.out.println("sql10    " + build(sql10));
		assertEquals("select * from sys_menu where name='rico' and age>18 and is_deleted=0", build(sql10));
		System.out.print("\n=============================\n");

	}

	@Test
	@Order(11)
	public void test11() {
		// 测试用例 11：子查询嵌套 + 主查询缺 where
		String sql11 =
				"select * from sys_menu parent_id in (select menu_id from sys_menu where type=1 name='root') status=1";
		System.out.println("sql11原始 " + sql11);
		System.out.println("sql11    " + build(sql11));
		assertEquals("select * from sys_menu where parent_id in (select menu_id from sys_menu where type=1 and " +
				"name='root') and status=1", build(sql11));
		System.out.print("\n=============================\n");

	}

	@Test
	@Order(12)
	public void test12() {
		//测试用例 12：带 having 的情况（having 前不需要动）
		String sql12 = "select type,count(*) c from sys_menu name='rico' group by type having c>10";
		System.out.println("sql12原始 " + sql12);
		System.out.println("sql12    " + build(sql12));
		assertEquals("select type,count(*) c from sys_menu where name='rico' group by type having c>10", build(sql12));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(13)
	public void test13() {
		// 测试用例 13：WHERE 后面紧跟左括号（exists/in 等常见场景）
		String sql13 =
				"select * from sys_menu where exists(select 1 from sys_role where role_id = sys_menu.id) and " +
						"deleted=0";
		System.out.println("sql13原始 " + sql13);
		System.out.println("sql13    " + build(sql13));
		assertEquals("select * from sys_menu where exists(select 1 from sys_role where role_id = sys_menu.id) and " +
				"deleted=0", build(sql13));
		System.out.print("\n=============================\n");

	}

	@Test
	@Order(14)
	public void test14() {
		// 测试用例 14：多个连续空格 + 换行符 + 制表符
		String sql14 = "select * from sys_menu    \n\t   where   \t\n  and   name='rico'   \t   and   type=1";
		System.out.println("sql14原始 " + sql14);
		System.out.println("sql14    " + build(sql14));
		assertEquals("select * from sys_menu where name='rico' and type=1", build(sql14));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(15)
	public void test15() {
		// 测试用例 15：条件里包含 AND 关键字作为字符串内容
		String sql15 = "select * from sys_menu where remark like '%and%' name='rico'";
		System.out.println("sql15原始 " + sql15);
		System.out.println("sql15    " + build(sql15));
		assertEquals("select * from sys_menu where remark like '%and%' and name='rico'", build(sql15));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(16)
	public void test16() {
		// 测试用例 16：limit 前置条件缺失 where
		String sql16 = "select * from sys_menu create_time >= '2025-01-01' limit 10";
		System.out.println("sql16原始 " + sql16);
		System.out.println("sql16    " + build(sql16));
		assertEquals("select * from sys_menu where create_time >= '2025-01-01' limit 10", build(sql16));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(17)
	public void test17() {
		// 测试用例 17：between 场景
		String sql17 = "select * from sys_menu create_time between '2025-01-01' and '2025-12-31' status=1";
		System.out.println("sql17原始 " + sql17);
		System.out.println("sql17    " + build(sql17));
		assertEquals("select * from sys_menu where create_time between '2025-01-01' and '2025-12-31' and status=1",
				build(sql17));
		System.out.print("\n=============================\n");

	}

	@Test
	@Order(18)
	public void test18() {
		// 测试用例 18：双引号标识符（MySQL/PostgreSQL 风格）
		String sql18 = "select * from sys_menu \"userId\"=123 \"isDeleted\"=false";
		System.out.println("sql18原始 " + sql18);
		System.out.println("sql18    " + build(sql18));
		assertEquals("select * from sys_menu where \"userId\"=123 and \"isDeleted\"=false", build(sql18));
		System.out.print("\n=============================\n");

	}

	@Test
	@Order(19)
	public void test19() {
		String sql19 = """
				select * from pms_attr_group where
						order by `sort`""";
		System.out.println("sql19原始 " + sql19);
		System.out.println("sql19    " + build(sql19));
		assertEquals("select * from pms_attr_group order by `sort`", build(sql19));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(20)
	public void test20() {
		String sql20 = "select * from (select * from a_table name='rico')";
		System.out.println("sql20原始 " + sql20);
		System.out.println("sql20    " + build(sql20));
		assertEquals("select * from (select * from a_table where name='rico')", build(sql20));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(21)
	public void test21() {
		String sql21 = "select *  (select * from a_table name='rico')";
		System.out.println("sql21原始 " + sql21);
		System.out.println("sql21    " + build(sql21));
		assertEquals("select * from (select * from a_table where name='rico')", build(sql21));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(22)
	public void test22() {
		String sql22 = """
				select a.*, c.`name` catelog_name, ag.attr_group_name from pms_attr a left join pms_category c on a.catelog_id = c.cat_id
				      LEFT JOIN pms_attr_attrgroup_relation agr on a.attr_id = agr.attr_id
				      LEFT JOIN pms_attr_group ag on agr.attr_group_id = ag.attr_group_id
				      where and a.attr_name like ?
				
				ORDER BY CREATE_TIME DESC""";
		System.out.println("sql22原始 " + sql22);
		System.out.println("sql22    " + build(sql22));
		String expected = "select a.*, c.`name` catelog_name, ag.attr_group_name from pms_attr a left join pms_category c on a.catelog_id = c.cat_id " +
				"LEFT JOIN pms_attr_attrgroup_relation agr on a.attr_id = agr.attr_id " +
				"LEFT JOIN pms_attr_group ag on agr.attr_group_id = ag.attr_group_id " +
				"where a.attr_name like ? ORDER BY CREATE_TIME DESC";
		assertEquals(expected.toLowerCase(), build(sql22).toLowerCase());
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(23)
	public void test23() {
		String sql23 = "select a.*, c.`name` catelog_name, ag.attr_group_name from pms_attr a left join pms_category c on a.catelog_id = c.cat_id";
		System.out.println("sql23原始 " + sql23);
		System.out.println("sql23    " + build(sql23));
		String expected = "select a.*, c.`name` catelog_name, ag.attr_group_name from pms_attr a left join pms_category c on a.catelog_id = c.cat_id";
		assertEquals(expected, build(sql23));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(24)
	public void test24() {
		String sql24 = "SELECT bu.id, bu.bind_user_time AS brokerageTime, " +
				"(SELECT SUM(price) FROM trade_brokerage_record r WHERE r.user_id = bu.id AND biz_type = 0 ) AS brokeragePrice, " +
				"(SELECT COUNT(1) FROM trade_brokerage_record r WHERE r.user_id = bu.id AND biz_type = 0 ) AS brokerageOrderCount, " +
				"(SELECT COUNT(1) FROM trade_brokerage_user c WHERE c.bind_user_id = bu.id AND c.deleted = FALSE) AS brokerageUserCount " +
				"FROM trade_brokerage_user AS bu where bu.deleted = false ORDER BY brokerageUserCount";
		System.out.println("sql24原始 " + sql24);
		System.out.println("sql24    " + build(sql24));
		String expected = "SELECT bu.id, bu.bind_user_time AS brokerageTime, " +
				"(SELECT SUM(price) FROM trade_brokerage_record r WHERE r.user_id = bu.id AND biz_type = 0 ) AS brokeragePrice, " +
				"(SELECT COUNT(1) FROM trade_brokerage_record r WHERE r.user_id = bu.id AND biz_type = 0 ) AS brokerageOrderCount, " +
				"(SELECT COUNT(1) FROM trade_brokerage_user c WHERE c.bind_user_id = bu.id AND c.deleted = FALSE) AS brokerageUserCount " +
				"FROM trade_brokerage_user AS bu where bu.deleted = false ORDER BY brokerageUserCount";
		assertEquals(expected.toLowerCase(), build(sql24).toLowerCase());
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(25)
	public void test25() {
		String sql25 = "select a.*, c.`name` catelog_name, ag.attr_group_id, ag.attr_group_name " +
				"from pms_attr a left join pms_category c on a.catelog_id = c.cat_id " +
				"LEFT JOIN pms_attr_attrgroup_relation agr on a.attr_id = agr.attr_id " +
				"LEFT JOIN pms_attr_group ag on agr.attr_group_id = ag.attr_group_id " +
				"where and a.attr_type = :attrType and a.attr_name like :attrName order by agr.attr_group_id asc, agr.attr_sort";
		String expected = "select a.*, c.`name` catelog_name, ag.attr_group_id, ag.attr_group_name " +
				"from pms_attr a left join pms_category c on a.catelog_id = c.cat_id " +
				"LEFT JOIN pms_attr_attrgroup_relation agr on a.attr_id = agr.attr_id " +
				"LEFT JOIN pms_attr_group ag on agr.attr_group_id = ag.attr_group_id " +
				"where a.attr_type = :attrType and a.attr_name like :attrName order by agr.attr_group_id asc, agr.attr_sort";
		System.out.println("sql25原始 " + sql25);
		System.out.println("sql25    " + build(sql25));
		assertEquals(expected.toLowerCase(), build(sql25).toLowerCase());
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(26)
	public void test26() {
		String sql26 = "select a.* from pms_attr a where a.catelog_id=:categoryId " +
				"and a.attr_name like :attrName " +
				"and not EXISTS (select 1 from pms_attr_attrgroup_relation r WHERE r.attr_id = a.attr_id) order by a.attr_id asc";
		String expected = "select a.* from pms_attr a where a.catelog_id=:categoryId " +
				"and a.attr_name like :attrName " +
				"and not EXISTS (select 1 from pms_attr_attrgroup_relation r WHERE r.attr_id = a.attr_id) order by a.attr_id asc";
		System.out.println("sql26原始 " + sql26);
		System.out.println("sql26    " + build(sql26));
		assertEquals(expected.toLowerCase(), build(sql26).toLowerCase());
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(27)
	public void test27() {
		// 测试用例 28：子查询里也有 group by having（递归测试）
		String sql27 =
				"select * from sys_menu dept_id in (select dept_id from sys_user name='admin' group by dept_id having count(*)>4) status=1";
		System.out.println("sql27原始 " + sql27);
		System.out.println("sql27    " + build(sql27));
		assertEquals("select * from sys_menu where dept_id in (select dept_id from sys_user where name='admin' group " +
				"by dept_id having count(*)>4) and status=1".toLowerCase(), build(sql27).toLowerCase());
		System.out.print("\n=============================\n");

	}


	@Test
	@Order(28)
	public void test28() {
		System.out.print("\n=============================\n");
		String sql28 = "select * from pms_category order by cat_id asc";
		System.out.println("sql28原始 " + sql28);
		System.out.println("sql28    " + build(sql28));
		assertEquals("select * from pms_category order by cat_id asc", build(sql28).toLowerCase());
		System.out.println(" =========================== ");

	}

	@Test
	@Order(29)
	public void test29() {
		String sql29 = """
				select * 
				from sys_menu 
				name='rico'
				""";
		System.out.println("sql29原始 " + sql29); // 输出: select * from sys_menu WHERE name='rico'
		System.out.println("sql29    " + build(sql29)); // 输出: select * from sys_menu WHERE name='rico'
		assertEquals("select * from sys_menu where name='rico'", build(sql29));
		System.out.print("\n=============================\n");

	}

	@Test
	@Order(30)
	public void test30() {
		String sql30 = """
				select * from pms_brand where
				""";
		System.out.println("sql30原始 " + sql30); // 输出: select * from pms_brand where
		System.out.println("sql30    " + build(sql30)); // 输出: select * from pms_brand
		assertEquals("select * from pms_brand", build(sql30));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(31)
	public void test31() {
		String sql31 = """
				select * from pms_brand where order by `sort` asc limit 10,10""";
		System.out.println("sql31原始 " + sql31); // 输出: select * from pms_brand where
		System.out.println("sql31    " + build(sql31)); // 输出: select * from pms_brand
		assertEquals("select * from pms_brand order by `sort` asc limit 10,10", build(sql31));
		System.out.print("\n=============================\n");
	}

	@Test
	@Order(32)
	public void test32() {
		String sql32 = "select * from pms_attr_group where";
		assertEquals("select * from pms_attr_group", build(sql32));
		System.out.println("处理前sql32：" + sql32);
		System.out.println("处理后sql32：" + build(sql32));
		System.out.println("--------------------------");
	}

	@Test
	@Order(33)
	public void test33() {
		String sql33 = "select * from pms_attr_group where order by `sort` asc, attr_group_name asc limit ?";
		String sql2where = build(sql33);
		assertEquals("select * from pms_attr_group order by `sort` asc, attr_group_name asc limit ?", sql2where);
		System.out.println("处理前sql33：" + sql33);
		System.out.println("处理后sql33：" + sql2where);
		System.out.println("--------------------------");

		String sql1WhereAnd = build(sql33);
		assertEquals("select * from pms_attr_group order by `sort` asc, attr_group_name asc limit ?", sql1WhereAnd);
		System.out.println("处理前sql33：" + sql33);
		System.out.println("处理后sql33：" + sql1WhereAnd);
	}

	@Test
	@Order(34)
	public void test34() {
		// 测试用例3：where后多个空格+and，再无其他条件
		String sql34 = "select * from user where    and order by create_time";
		String sqlwhere = build(sql34);
		assertEquals("select * from user order by create_time", sqlwhere);
		System.out.println("处理前sql34：" + sql34);
		System.out.println("处理后sql34：" + sqlwhere);
		System.out.println("--------------------------");
	}

	@Test
	@Order(35)
	public void tes35() {
		// 测试用例4：where后有有效条件（不处理）
		String sql35 = "select * from user where name = 'test' order by age";
		String sqlwhere = build(sql35);
		assertEquals("select * from user where name = 'test' order by age", sqlwhere);
		System.out.println("处理前sql35：" + sql35);
		System.out.println("处理后sql35：" + sqlwhere);
		System.out.println("--------------------------");
	}

	@Test
	@Order(36)
	public void test36() {
		// 测试用例5：where后换行+or，再跟limit
		String sql36 = "select * from order where\n   or limit 10";
		String sqlwhere = build(sql36);
		assertEquals("select * from order limit 10", sqlwhere);
		System.out.println("处理前sql36：" + sql36);
		System.out.println("处理后sql36：" + sqlwhere);
	}

	@Test
	@Order(37)
	public void test37() {
		String sql37 = "select * from pms_attr_group where order by `sort` asc, attr_group_name asc limit ?";
		String sqlwhere = build(sql37);
		assertEquals("select * from pms_attr_group order by `sort` asc, attr_group_name asc limit ?", sqlwhere);
		System.out.println("处理前sql37：" + sql37);
		System.out.println("处理后sql37：" + sqlwhere);
		System.out.println("--------------------------");
	}

	@Test
	@Order(38)
	public void test38() {
		String sql38 = "select a.*, c.`name` catelog_name, ag.attr_group_name from pms_attr a " +
				"left join pms_category c on a.catelog_id = c.cat_id " +
				"LEFT JOIN pms_attr_attrgroup_relation agr on a.attr_id = agr.attr_id " +
				"LEFT JOIN pms_attr_group ag on agr.attr_group_id = ag.attr_group_id " +
				"where order by agr.attr_group_id asc, agr.attr_sort";
		String sqlwhere = build(sql38);
		String expected = "select a.*, c.`name` catelog_name, ag.attr_group_name from pms_attr a " +
				"left join pms_category c on a.catelog_id = c.cat_id " +
				"LEFT JOIN pms_attr_attrgroup_relation agr on a.attr_id = agr.attr_id " +
				"LEFT JOIN pms_attr_group ag on agr.attr_group_id = ag.attr_group_id " +
				"order by agr.attr_group_id asc, agr.attr_sort";
		System.out.println("处理前sql38：" + sql38);
		System.out.println("处理后sql38：" + sqlwhere);
		assertEquals(expected.toLowerCase(), sqlwhere.toLowerCase());
		System.out.println("--------------------------");
	}

	@Test
	@Order(39)
	public void test39() {
		String sql39 = """
				select a.*, c.`name` catelog_name, ag.attr_group_id, ag.attr_group_name from pms_attr a
				left join pms_category c on a.catelog_id = c.cat_id
				LEFT JOIN pms_attr_attrgroup_relation agr on a.attr_id = agr.attr_id
				LEFT JOIN pms_attr_group ag on agr.attr_group_id = ag.attr_group_id
				where
				  a.catelog_id = :catelogId
				  and a.attr_type = :attrType
				  and a.attr_name like :attrName
				order by agr.attr_group_id asc, agr.attr_sort""";
		String sqlwhere = build(sql39);
		String expected =
				"select a.*, c.`name` catelog_name, ag.attr_group_id, ag.attr_group_name from pms_attr a " +
				"left join pms_category c on a.catelog_id = c.cat_id " +
						"LEFT JOIN pms_attr_attrgroup_relation agr on a.attr_id = agr.attr_id " +
						"LEFT JOIN pms_attr_group ag on agr.attr_group_id = ag.attr_group_id " +
						"where " +
						"a.catelog_id = :catelogId " +
						"and a.attr_type = :attrType " +
						"and a.attr_name like :attrName " +
						"order by agr.attr_group_id asc, agr.attr_sort";
		assertEquals(expected.toLowerCase(), sqlwhere.toLowerCase());
		System.out.println("处理前sql39：" + sql39);
		System.out.println("处理后sql39：" + sqlwhere);
	}

	@Test
	@Order(40)
	public void test40() {
		String sql40 = "select a.*, c.`name` catelog_name, ag.attr_group_id, ag.attr_group_name from pms_attr a " +
				"where a.catelog_id=:categoryId " +
				"and a.attr_name like :attrName " +
				"and not EXISTS (select 1 from pms_attr_attrgroup_relation r WHERE r.attr_id = a.attr_id) " +
				"order by a.attr_id asc";
		String sqlwhere = build(sql40);
		String expected = "select a.*, c.`name` catelog_name, ag.attr_group_id, ag.attr_group_name from pms_attr a " +
				"where a.catelog_id=:categoryId " +
				"and a.attr_name like :attrName " +
				"and not EXISTS (select 1 from pms_attr_attrgroup_relation r WHERE r.attr_id = a.attr_id) " +
				"order by a.attr_id asc";
		System.out.println("处理前sql40：" + sql40);
		System.out.println("处理后sql40：" + sqlwhere);
		assertEquals(expected.toLowerCase(), sqlwhere.toLowerCase());
	}

	@Test
	@Order(41)
	public void test41() {
		String sql41 = "select * from pms_sku_info where and brand_id = :brandId " +
				"AND price BETWEEN :minPrice AND :maxPrice " +
				"and (sku_name like :key or sku_description like :key) ORDER BY CREATE_TIME DESC";
		String sqlwhere = build(sql41);
		String expected = "select * from pms_sku_info where brand_id = :brandId " +
				"AND price BETWEEN :minPrice AND :maxPrice " +
				"and (sku_name like :key or sku_description like :key) ORDER BY CREATE_TIME DESC";
		System.out.println("处理前sql41：" + sql41);
		System.out.println("处理后sql41：" + sqlwhere);
		assertEquals(expected.toLowerCase(), sqlwhere.toLowerCase());
	}

	@Test
	@Order(42)
	public void test42() {
		String sql42 = "select * from pms_sku_info where and brand_id = :brandId " +
				"AND price BETWEEN :minPrice AND :maxPrice " +
				"(sku_name like :key or sku_description like :key) ORDER BY CREATE_TIME DESC";
		String sqlwhere = build(sql42);
		String expected = "select * from pms_sku_info where brand_id = :brandId " +
				"AND price BETWEEN :minPrice AND :maxPrice " +
				"and (sku_name like :key or sku_description like :key) ORDER BY CREATE_TIME DESC";
		System.out.println("处理前sql42：" + sql42);
		System.out.println("处理后sql42：" + sqlwhere);
		assertEquals(expected.toLowerCase(), sqlwhere.toLowerCase());
	}

	@Test
	@Order(43)
	public void test43() {
		String sql43 = """
				select * from pms_sku_info where
				and (sku_name like :key or sku_desc like :key)
				order by sku_name asc, sku_id asc""";
		String sqlwhere = build(sql43);
		String expected = "select * from pms_sku_info where (sku_name like :key or sku_desc like :key) order by sku_name asc, sku_id asc";
		System.out.println("处理前sql43：" + sql43);
		System.out.println("处理后sql43：" + sqlwhere);
		assertEquals(expected.toLowerCase(), sqlwhere.toLowerCase());
	}

	@Test
	@Order(44)
	public void test44() {
		String sql44 = "select * from wms_ware_info where name like :key or address like :key or areacode like :key order by id asc, name asc";
		String sqlwhere = build(sql44);
		String expected = "select * from wms_ware_info where name like :key or address like :key or areacode like :key order by id asc, name asc";
		System.out.println("处理前sql44：" + sql44);
		System.out.println("处理后sql44：" + sqlwhere);
		assertEquals(expected.toLowerCase(), sqlwhere.toLowerCase());
	}

	@Test
	@Order(45)
	public void test45() {
		String sql45 = """
				select id, order_no, customer, amount, status, crate_time from mall_order where deleted = 0 and status = :status and order_no like :orderNo and customer like :customer and amount = :amount AND crate_time <= :orderTimeEnd order by crate_time desc""";
		String sqlwhere = build(sql45);
		String expected = "select id, order_no, customer, amount, status, crate_time from mall_order where deleted = 0 and status = :status and order_no like :orderNo and customer like :customer and amount = :amount AND crate_time <= :orderTimeEnd order by crate_time desc";
		System.out.println("处理前sql45：" + sql45);
		System.out.println("处理后sql45：" + sqlwhere);
		assertEquals(expected.toLowerCase(), sqlwhere.toLowerCase());
	}

	/**
	 * 回归：列名内嵌 SQL 关键字子串不能被"修复"破坏（历史 bug：无词边界的 replaceAll
	 * 把 date_from 改成 "date_ from"、android 改成 "roid"、orderdate 整条件前缀被剥）。
	 */
	@Test
	@Order(46)
	public void testKeywordSubstringColumnNames() {
		assertEquals("select date_from, time_from from orders where id = :id",
				build("SELECT date_from, time_from FROM orders WHERE id = :id"));
		assertEquals("select * from t where x = 1 and android = 2",
				build("select * from t where x = 1 and android = 2"));
		assertEquals("select * from t where orderdate = 1",
				build("select * from t where orderdate = 1"));
		assertEquals("select * from t where orscore > 3 and band = 'X'",
				build("select * from t where orscore > 3 and band = 'X'"));
	}

	/**
	 * 回归：字符串字面量内容不得被关键字小写/替换改写。
	 */
	@Test
	@Order(47)
	public void testStringLiteralsPreserved() {
		assertEquals("select * from t where name = 'In Stock Only'",
				build("select * from t WHERE name = 'In Stock Only'"));
		assertEquals("select * from t where note = 'select from where'",
				build("SELECT * FROM t WHERE note = 'select from where'"));
		assertEquals("select * from t where id in (:ids) and name like '%from%'",
				build("select * from t where id in (:ids) and name like '%from%'"));
	}

	/**
	 * 修复功能本身仍然有效：残缺 WHERE/多余 AND 会被修好
	 */
	@Test
	@Order(48)
	public void testRealFixesStillWork() {
		assertEquals("select * from t where age > :a",
				build("SELECT * FROM t where AND age > :a"));
		assertEquals("select * from t where a=1 and b=2",
				build("select * from t where a=1 and and b=2"));
	}

	/**
	 * 未闭合引号的畸形SQL尽力而为、不抛异常
	 */
	@Test
	@Order(49)
	public void testUnclosedQuoteNoThrow() {
		String out = build("select * from t where name = 'rico");
		assertNotNull(out);
	}

	/**
	 * generateCountSql: GROUP BY 应数分组数(旧实现替换 selectItems 会返回每组一行)
	 */
	@Test
	@Order(50)
	public void testCountGroupBy() {
		String countSql = generateCountSql("select dept, count(*) c from emp group by dept");
		assertEquals("select count(*) from (SELECT dept, count(*) c FROM emp GROUP BY dept) copilot_count_t",
				countSql, "GROUP BY 查询的 count 应包裹派生表数分组数, 而不是返回每组一行");
	}

	/**
	 * generateCountSql: DISTINCT 应数去重行(旧实现 count 全部行导致总数偏大)
	 */
	@Test
	@Order(51)
	public void testCountDistinct() {
		String countSql = generateCountSql("select distinct dept from emp");
		assertEquals("select count(*) from (SELECT DISTINCT dept FROM emp) copilot_count_t",
				countSql);
	}

	/**
	 * generateCountSql: UNION 不再抛异常, 包裹派生表
	 */
	@Test
	@Order(52)
	public void testCountUnion() {
		String countSql = generateCountSql("select id from a union select id from b");
		assertEquals("select count(*) from (SELECT id FROM a UNION SELECT id FROM b) copilot_count_t",
				countSql);
	}

	/**
	 * generateCountSql: 子查询里的 ORDER BY/LIMIT 保留, 只剥离最外层
	 */
	@Test
	@Order(53)
	public void testCountSubqueryOrderByPreserved() {
		String countSql = generateCountSql(
				"select * from emp where id in (select id from dept order by x limit 1) order by id");
		assertEquals("select count(*) from (SELECT * FROM emp WHERE id IN (SELECT id FROM dept ORDER BY x LIMIT 1)) copilot_count_t",
				countSql, "子查询里的 ORDER BY/LIMIT 是业务语义必须保留, 只剥离最外层 order by id");
	}

	/**
	 * generateCountSql: 最外层 ORDER BY/LIMIT/OFFSET 被剥离(对 count 无意义)
	 */
	@Test
	@Order(54)
	public void testCountStripsOuterOrderByAndLimit() {
		String countSql = generateCountSql("select * from emp order by id limit 10 offset 5");
		assertEquals("select count(*) from (SELECT * FROM emp) copilot_count_t",
				countSql, "最外层 order by/limit/offset 应被剥离");
	}

	/**
	 * 评审2 P0-1: normalizeWhitespace 把换行折成空格后, `--` 行注释会把下一行的 WHERE
	 * 条件并进注释里, 数据库端条件失效、查询范围悄悄扩大。期望: 注释与其结尾换行原样
	 * 保留, 注释后面的条件仍在注释作用范围之外。
	 */
	@Test
	@Order(55)
	public void testLineCommentDoesNotSwallowFollowingCondition() {
		// 评审2 P0-1 修复: 行注释整行删除(注释不影响查询结果), 其后的条件重新相接,
		// 不会再有"换行被折成空格后条件并进注释"的空间
		String out = build("select * from book where price > 10 -- SQL分页支持\n  and stock > 0");
		assertEquals("select * from book where price > 10 and stock > 0", out);
	}

	/**
	 * 评审2 P0-1 同族: MySQL 的 `#` 行注释同样按行生效, 折叠换行会把注释后面的条件并进注释里。
	 */
	@Test
	@Order(56)
	public void testHashCommentDoesNotSwallowFollowingCondition() {
		String out = build("select * from t # note\n where x = 1");
		assertEquals("select * from t where x = 1", out);
	}

	/**
	 * 评审2 P0-1 同族: 块注释里常是优化器 hint(如 Oracle 的加号提示),
	 * 其中出现的关键字/AND 不能被修复管线改写。
	 */
	@Test
	@Order(57)
	public void testBlockCommentContentPreserved() {
		// 块注释里的 WHERE 大写词是故意放的: 旧管线会把它一起小写化(hint 内容被改写)
		String out = build("select /*+ INDEX(t WHERE test) */ * from t where a = 1 and");
		assertTrue(out.contains("/*+ INDEX(t WHERE test) */"), "块注释内容必须原样保留: " + out);
		assertTrue(!out.trim().endsWith("and"), "尾部多余的 and 应被修掉: " + out);
	}

	/**
	 * 边界: 注释在语句结尾(后面没有内容), 原样保留即可。
	 */
	@Test
	@Order(58)
	public void testTrailingLineCommentRemovedNotFolded() {
		// 语句结尾的行注释: 整行删除, 条件完整保留、不带多余的 and
		String out = build("select * from t where a = 1 -- WHERE done");
		assertEquals("select * from t where a = 1", out);
	}

	/**
	 * 边界: 字符串字面量里的 -- 不是注释, 不能被当注释遮蔽(遮蔽顺序: 先字面量后注释)。
	 */
	@Test
	@Order(59)
	public void testDoubleDashInsideLiteralNotTreatedAsComment() {
		String out = build("select * from t where a = '--x' and b = 1 and");
		assertTrue(out.contains("'--x'"), "字面量里的 -- 应原样保留: " + out);
		assertTrue(out.contains("and b = 1") || out.contains("and b=1"), "字面量后的条件不能被当成注释丢掉: " + out);
	}

	/**
	 * 独立评审(问题1)回归: 块注释在语句末尾——占位符不得被 trim 剥掉边界后以控制字符
	 * 残骸泄漏进产物, 也不得被条件切分器当成一个独立条件而在前面补 and
	 */
	@Test
	@Order(60)
	public void testTrailingBlockCommentNoPlaceholderLeak() {
		String out = build("select * from t where a = 1 /*+ hint */");
		assertTrue(out.contains("a = 1 /*+ hint */"), "结尾块注释应原样归位且不被补 and: " + out.replace('\u0001', '#').replace('\u0002', '#'));
		assertFalse(out.contains("and /*"), "注释前不该多出 and: " + out);
	}

	/**
	 * 独立评审(问题1)回归: 块注释在语句开头——占位符前导哨兵被 trim 剥掉后
	 * 会漏出裸数字+孤立哨兵(实测旧输出以 "0\u0002 " 开头), 注释本体丢失
	 */
	@Test
	@Order(61)
	public void testLeadingBlockCommentPreservedAtStart() {
		String out = build("/*+ INDEX(t) */ select * from t where a = 1");
		assertTrue(out.startsWith("/*+ INDEX(t) */ select"), "开头块注释必须完整保留在最前面: " + out.replace('\u0001', '#').replace('\u0002', '#'));
	}

	/**
	 * 独立评审(问题1)回归: 块注释夹在两个条件之间——前后都不补 and, 注释归位
	 */
	@Test
	@Order(62)
	public void testBlockCommentBetweenConditions() {
		String out = build("select * from t where a = 1 /* c */ and b = 2");
		assertTrue(out.contains("a = 1 /* c */ and b = 2"), "句中块注释原样归位, 不粘连 and: " + out.replace('\u0001', '#').replace('\u0002', '#'));
	}

	/**
	 * 独立评审(问题2)回归: 反引号标识符里的 # 不是注释起点,
	 * 整句不能被截断(旧实现把 # 后直到行尾全部丢弃, 条件无声消失)
	 */
	@Test
	@Order(63)
	public void testHashInsideBacktickNotComment() {
		String out = build("select `a#b` from t where z = 1");
		assertTrue(out.contains("`a#b`"), "反引号标识符必须完整: " + out);
		assertTrue(out.contains("z = 1"), "where 条件不能丢: " + out);
	}

	/**
	 * 独立评审(问题2)回归: 双引号串里的 # 同样不是注释(MySQL 默认模式下双引号是字符串)
	 */
	@Test
	@Order(64)
	public void testHashInsideDoubleQuoteNotComment() {
		String out = build("select * from t where name = \"#x\" and b = 1");
		assertTrue(out.contains("\"#x\""), "双引号值必须完整: " + out);
		assertTrue(out.contains("b = 1"), "and 条件不能丢: " + out);
	}

	/**
	 * 独立评审(问题4)回归: 行注释里的英文撇号不得把其后的引号配对搅乱——
	 * 注释整体先按词法识别, 注释内容不参与字符串配对
	 */
	@Test
	@Order(65)
	public void testApostropheInsideLineCommentNotBreakLiteralPairing() {
		String out = build("select * from t where a = 1 -- don't\n and b = 'x'");
		assertTrue(out.contains("b = 'x'"), "注释后的字符串条件必须保住: " + out.replace('\u0001', '#').replace('\u0002', '#'));
		assertTrue(!out.contains("don"), "行注释应被删除: " + out);
	}

	/**
	 * 独立评审(问题3)回归: 单独 \r 作行结束符(老 Mac/混合换行)时行注释也要正确止步,
	 * 不得按"到文本结尾"把注释之后的全部语句丢弃
	 */
	@Test
	@Order(66)
	public void testLoneCarriageReturnEndsLineComment() {
		String out = build("select * from t where a = 1 -- c\r and b = 2");
		assertTrue(out.contains("and b = 2"), "\r 之后的条件不能被丢: " + out);
	}

	/**
	 * 覆盖独立评审探针场景: 减号连写不后跟空白时不是注释,
	 * a=-1--2 这类表达式不能被当注释截断
	 */
	@Test
	@Order(67)
	public void testDoubleDashNotFollowedBySpaceIsNotComment() {
		String out = build("select * from t where a = -1--2 and b = 1 and");
		assertTrue(out.contains("-1--2"), "a=-1--2 不是注释, 必须原样保留: " + out);
		assertTrue(out.contains("b = 1"), "后续条件不能丢: " + out);
	}

	/**
	 * 覆盖实际部署形态: 模板文件常以 \r\n 换行, 行注释删除要正确止步于 \r\n 行尾
	 */
	@Test
	@Order(68)
	public void testCrlfTemplateLineComment() {
		String out = build("select * from book where price > 10 -- 分页支持\r\n  and stock > 0");
		assertEquals("select * from book where price > 10 and stock > 0", out);
	}

	/**
	 * 独立评审问题1 的总不变量: 无论注释形态多刁钻(未闭合块注释、开头/结尾块注释、
	 * 撇号行注释混合), 发给数据库的产物里不允许出现任何占位符哨兵/控制字符残骸
	 */
	@Test
	@Order(69)
	public void testNoControlCharLeaksForCommentShapes() {
		String[] inputs = {
				"select * from t where a = 1 /*+ hint */",
				"/*+ INDEX(t) */ select * from t where a = 1",
				"select * from t where a = 1 /* 未闭合",
				"select * from t where a = 1 -- don't\n and b = 'x'",
				"select /*+ A and WHERE */ * from t where x = 1 and",
				"select * from t where `Order` = 1 and",
		};
		for (String in : inputs) {
			String out = build(in);
			for (char ch : new char[] {'\u0001', '\u0002', '\uE000', '\uE001'}) {
				assertFalse(out.indexOf(ch) >= 0,
						"产物不得含哨兵字符 U+" + Integer.toHexString(ch) + " (输入: " + in + ") 实际: " + out);
			}
		}
	}

	/**
	 * 评审2 P1-3: MySQL 默认模式下 \' 是合法转义, 遮蔽器过去只认 ''(两个单引号),
	 * 把被转义的引号当成字面量结束, 从这往后字符串边界全部错位——查询条件值被改写
	 * 后才发给数据库, 语法合法、结果悄悄错。
	 */
	@Test
	@Order(70)
	public void testMysqlBackslashEscapeLiteralNotBroken() {
		String out = build("select * from t where a = 'it\\'s' and b = 'x'");
		assertTrue(out.contains("'it\\'s'"), "反斜杠转义引号必须原样保留, 实际: " + out);
		assertTrue(out.contains("'x'"), "第二个字面量的边界不能错位, 实际: " + out);
		assertFalse(out.contains("'it\\' and s'"), "旧缺陷形态(边界错位后拼出的怪值)不得出现: " + out);
	}

	/** 评审2 P1-3: \\ 是转义的反斜杠本身, 其后的引号仍是字面量结束。 */
	@Test
	@Order(71)
	public void testDoubleBackslashBeforeQuoteStillClosesLiteral() {
		String out = build("select * from t where a = 'c:\\\\' and b = 'x'");
		assertTrue(out.contains("and b = 'x'"), "路径值以双反斜杠结尾时后面条件必须完好: " + out);
	}

	/** 评审2 P1-3: \' 识别后, Oracle 风格 ''(两个单引号)转义不能退化。 */
	@Test
	@Order(72)
	public void testOracleDoubleQuoteEscapeStillWorks() {
		String out = build("select * from t where a = 'it''s' and b = 'x'");
		assertTrue(out.contains("'it''s'"), "'' 转义必须继续原样保留, 实际: " + out);
		assertTrue(out.contains("b = 'x'"), "实际: " + out);
	}

	/**
	 * 评审2 P1-4: 反引号标识符是"原样保留大小写"的语法, 关键字小写规则不该把它改小写
	 * (Linux 上 lower_case_table_names=0 的 MySQL 会因此查不到表)。
	 */
	@Test
	@Order(73)
	public void testBacktickIdentifierCasePreserved() {
		String out = build("select id from `ORDER`");
		assertTrue(out.contains("`ORDER`"), "反引号标识符大小写必须保留, 实际: " + out);
	}

	/** 评审2 P1-4: 反引号表名 + 需要修复的语句, 修复照常做, 标识符大小写照旧保留。 */
	@Test
	@Order(74)
	public void testBacktickIdentifierCaseKeptWhileFixing() {
		String out = build("select * from `Order` name='rico'");
		assertTrue(out.contains("`Order` where name='rico'"), "补的 where 要有, 反引号大小写要留, 实际: " + out);
	}

	/** 评审2 P1-4: 反引号标识符内部的空格/关键字样文本不参与修复(它整体是一个标识符)。 */
	@Test
	@Order(75)
	public void testBacktickIdentifierInnerTextUntouched() {
		String out = build("select * from `my from tbl` where x=1");
		assertTrue(out.contains("`my from tbl`"), "反引号内的 from 不能当关键字处理, 实际: " + out);
	}

	/**
	 * 评审2 P2-1: 派生表 + as 别名 + 多余的 and ——旧实现直接放弃修复(原样返回坏 SQL),
	 * 且修复失败时会比原样更错。允许两种正确结果: 修对, 或原样返回坏 SQL 交给数据库
	 * 报语法错; 绝不接受"改得更错"(比如把别名挤掉、把条件拆开)。
	 */
	@Test
	@Order(76)
	public void testDerivedTableAliasDanglingAndNotMadeWorse() {
		String in = "select * from (select id from t) as x where and y = 1";
		String out = build(in);
		assertTrue(out.contains("y = 1"), "条件本体不能丢, 实际: " + out);
		assertFalse(out.contains(") where x where"), "旧缺陷: 别名 x 被挤进条件区, 实际: " + out);
		assertFalse(out.contains("as x where and"), "要么修掉多余的 and, 要么别改: " + out);
	}

	/** 评审2 P2-1: 派生表 + 别名(无 as) + 多余的 and, 与上一条处理思路相同。 */
	@Test
	@Order(77)
	public void testDerivedTableAliasNoAsDanglingAnd() {
		String in = "select * from (select id from t) x where and y = 1";
		String out = build(in);
		assertTrue(out.contains("y = 1"), "条件本体不能丢, 实际: " + out);
		assertFalse(out.contains(") where x where"), "别名不能被挤进条件区: " + out);
	}

	/** 评审2 P2-1: join 语句尾部多余 and, 修不掉就原样返回, 不许改得更错。 */
	@Test
	@Order(78)
	public void testJoinTrailingAndNotMadeWorse() {
		String in = "select * from t join u on t.id = u.tid where x = 1 and";
		String out = build(in);
		assertTrue(out.contains("x = 1"), "条件不能丢: " + out);
		assertTrue(out.contains("join u on t.id = u.tid"), "join 结构不能被破坏: " + out);
		// 修好 = 尾部 and 去掉; 修不动 = 原样。两者都算不恶化
		assertTrue(out.equals(in) || !out.trim().toLowerCase().endsWith(" and"),
				"语句末尾多余的 and 要么被修掉, 要么保持原样, 不许多出别的东西: " + out);
	}

	/**
	 * 评审2 P2-1 守卫: 修复器对"能修的形态"仍要能修——简单表 + 别名 + 多余的 and 是
	 * 原本就支持的场景, 新逻辑不许把它退化。
	 */
	@Test
	@Order(79)
	public void testSimpleAliasedTableStillFixed() {
		String out = build("select * from t x where and y = 1");
		assertEquals("select * from t x where y = 1", out);
	}

	/** 评审2 P1-3 联动 P0-1: 字面量里的 \' 与注释符混在一起, 两边判定都不能错。 */
	@Test
	@Order(80)
	public void testEscapeAndCommentMixed() {
		String out = build("select * from t where a = '-- x' -- 行注释\n and b = 'y\\'z'");
		assertTrue(out.contains("'-- x'"), "值里的 -- 不是注释: " + out);
		assertTrue(out.contains("'y\\'z'"), "转义引号值原样保留: " + out);
		assertTrue(out.contains("and b = "), "行注释后的条件不能并进注释: " + out);
	}

	/** 评审2 P1-3: 含反斜杠转义但引号本来就不配对的输入, 不得把 SQL 改得更错。 */
	@Test
	@Order(81)
	public void testUnbalancedQuoteWithBackslashNoWorse() {
		String in = "select * from t where a = 'it\\'s";
		String out = build(in);
		assertTrue(out.contains("select * from t"), "主干不能丢: " + out);
		assertFalse(out.indexOf('\u0001') >= 0 || out.indexOf('\uE000') >= 0,
				"占位符不得泄漏: " + out);
	}

	/**
	 * 独立评审(第二轮)问题①：反引号列名遮蔽成占位符后，条件区扫描必须把它整体当
	 * 一个列名处理。回归形态：where `Order` = 1 and 曾产出 where `Order` and = 1（坏 SQL）。
	 */
	@Test
	@Order(82)
	public void testBacktickedColumnAtConditionStartSurvivesFix() {
		String out = build("select * from t where `Order` = 1 and");
		assertTrue(out.contains("where `Order` = 1"), "反引号列名+比较符不能被拆开重排: " + out);
		assertFalse(out.contains("`Order` and ="), "旧回归形态: " + out);
	}

	@Test
	@Order(83)
	public void testBacktickedColumnAfterMissingWhereFix() {
		String out = build("select * from t and `Order` = 1");
		assertTrue(out.contains("where `Order` = 1"), "补 where 后反引号列名完整: " + out);
	}

	@Test
	@Order(84)
	public void testBacktickedColumnWithLikeAndTrailingAnd() {
		String out = build("select * from t where `name` like 'x' and");
		assertTrue(out.contains("where `name` like 'x'"), "like 条件不能被重排: " + out);
		assertFalse(out.trim().toLowerCase().endsWith(" and"), "语句末尾多余的 and 要删掉: " + out);
	}

	/**
	 * 独立评审(第二轮)问题④：maskComments 的双引号串分支要和单引号同款——MySQL 默认
	 * 模式下 \" 是串内转义, 不能被当成串尾, 否则串尾之后的 -- 会被当行注释、条件消失。
	 */
	@Test
	@Order(85)
	public void testDoubleQuotedStringBackslashEscapeNotTreatedAsComment() {
		String out = build("select * from t where a = \"x\\\" -- y\" and b = 1");
		assertTrue(out.contains("and b = 1"), "双引号串里转义后的 -- 之后仍是值, 条件不能丢: " + out);
	}

	@Test
	@Order(86)
	@DisplayName("P2-1收尾: 带别名表的语句末尾多余的 or 要删掉(此前命中别名+where提前返回, 整段不修)")
	void danglingOrAfterAliasedTableIsRemoved() {
		String out = build("select * from t x where a = 1 or");
		assertEquals("select * from t x where a = 1", out, "语句末尾多余的 or 应删除");
	}

	@Test
	@Order(87)
	@DisplayName("P2-1收尾: as 别名表语句末尾多余的 and 同样要删")
	void danglingAndAfterAsAliasIsRemoved() {
		String out = build("select * from t as x where a = 1 and");
		assertEquals("select * from t as x where a = 1", out, "语句末尾多余的 and 应删除");
	}

	@Test
	@Order(88)
	@DisplayName("P2-1收尾: union 分支末尾多余的 and 要删")
	void danglingAndAfterUnionBranchIsRemoved() {
		String out = build("select * from t where a = 1 union select * from u where b = 2 and");
		assertEquals("select * from t where a = 1 union select * from u where b = 2", out,
				"union 后半句语句末尾多余的 and 应删除: " + out);
	}

	@Test
	@Order(89)
	@DisplayName("P2-1收尾: 派生表括号前多余的 and 要删")
	void danglingAndBeforeClosingParenIsRemoved() {
		String out = build("select * from (select id from t where b = 2 and) as x where x.id > 0");
		assertFalse(out.toLowerCase().matches(".*\\band\\s*\\).*"), "派生表括号前不应残留多余的 and: " + out);
	}

	@Test
	@Order(90)
	@DisplayName("P2-1收尾: 派生表带别名且没有 where 时, 别名不能被当条件补出 where x(错误形态更隐蔽)")
	void aliasedDerivedTableWithoutWhereStaysClean() {
		String out = build("select * from (select id from t) x");
		assertFalse(out.contains("where x"), "别名 x 被当条件拼出 where x: " + out);
		String out2 = build("select * from t x");
		assertFalse(out2.contains("where x"), "简单表别名同样不能拼出 where x: " + out2);
	}

	@Test
	@Order(91)
	@DisplayName("P2-1独立评审M1: 表别名后跟 for update 的查询, 修复管线不能改坏后回退刷告警")
	public void forUpdateWithAliasFixesSilently() {
		// 独立评审探针实测: 旧代码把 `select * from t x for update` 改成
		// `select * from t where x for and update`(坏), 冒烟校验回退原文并打 WARN。
		// 根因: fixWhereAnd 提前返回判断写的是 startsAfterAlias(..., "for ") 带尾空格,
		// normalizeWhitespace 已把连续空白压成一个, 该判断永远为假。
		Logger sqlLogger = (Logger) LoggerFactory.getLogger(SQLUtils.class);
		Level oldLevel = sqlLogger.getLevel();
		sqlLogger.setLevel(Level.DEBUG);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		sqlLogger.addAppender(appender);
		try {
			String out = build("select * from t x for update");
			assertTrue(out.toLowerCase().contains("for update"), "行锁子句必须保留: " + out);
			assertFalse(out.toLowerCase().contains("where x"), "别名 x 被当条件拼出 where x: " + out);
			boolean warned = appender.list.stream()
					.anyMatch(e -> e.getLevel() == Level.WARN && e.getFormattedMessage().contains("无法解析"));
			assertFalse(warned, "该形态应直接修对, 不该走改坏后回退并打告警(提前返回判断失效): "
					+ appender.list.stream().filter(e -> e.getLevel() == Level.WARN)
					.findFirst().map(ILoggingEvent::getFormattedMessage).orElse(""));
		} finally {
			sqlLogger.detachAppender(appender);
			appender.stop();
			sqlLogger.setLevel(oldLevel);
		}
	}
}
