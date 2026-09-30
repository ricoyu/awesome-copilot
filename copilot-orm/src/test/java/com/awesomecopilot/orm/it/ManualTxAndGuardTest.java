package com.awesomecopilot.orm.it;

import com.awesomecopilot.orm.dao.CriteriaDeleteBuilder;
import com.awesomecopilot.orm.dao.CriteriaQueryBuilder;
import com.awesomecopilot.orm.it.entity.Book;
import com.awesomecopilot.orm.it.entity.Note;
import com.awesomecopilot.orm.it.entity.Product;
import com.awesomecopilot.orm.it.entity.Shelf;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 评审2 P1-5/P1-6/P1-7/P1-8 的回归测试（先写测试跑出失败，再修生产代码）。
 *
 * @author Rico Yu
 */
class ManualTxAndGuardTest extends AbstractOrmIntegrationTest {

	// ---------- P1-7: begin() 手动事务 + deleteBy()/query() 链路 ----------

	@Test
	@DisplayName("P1-7: 手动事务下 deleteBy().execute() 与 begin/commit 是同一个连接和事务")
	void deleteByBuilderJoinsManualTransaction() {
		seedStandardBooks(); // 5 本
		long before = countBooks();

		jpaDao.begin();
		int affected = jpaDao.deleteBy(Book.class).eq("author", "周志明").execute();
		jpaDao.commit();

		assertEquals(1, affected, "条件命中 1 本（评审2 修复前该调用直接抛 TransactionRequiredException）");
		assertEquals(before - 1, countBooks(), "删除应真实生效");
	}

	@Test
	@DisplayName("P1-7: 手动事务回滚后 deleteBy().execute() 的删除不生效")
	void deleteByBuilderRollbackReverts() {
		seedStandardBooks();
		long before = countBooks();

		jpaDao.begin();
		jpaDao.deleteBy(Book.class).eq("author", "周志明").execute();
		jpaDao.rollback();

		assertEquals(before, countBooks(), "rollback 后书应全部还在——证明删除确实跑在 begin 的那个事务里");
	}

	@Test
	@DisplayName("P1-7: 同一手动事务里 query/deleteBy 的 builder 多次复用, EM 不会中途被关闭")
	void buildersReuseSameConnectionAcrossManualTransaction() {
		seedStandardBooks(); // 5 本

		jpaDao.begin();
		// 第一次 findList: builder 结束时走 closeIfNeeded, 手动事务活跃时必须不关 EM
		assertEquals(1, jpaDao.query(Book.class).eq("author", "Bruce").findList().size());
		// 同事务里再执行删除
		assertEquals(1, jpaDao.deleteBy(Book.class).eq("author", "Brian").execute());
		// 第二次 findList: 若第一次把共享 EM 关掉, 这里会抛 EntityManager 已关闭;
		// 且应看到本事务刚删掉 Brian 后的 4 本(未提交状态)
		assertEquals(4, jpaDao.query(Book.class).findList().size(), "同事务第二次查询应看到刚删后的结果");
		jpaDao.commit();

		assertEquals(4, countBooks(), "提交后删除生效");
	}

	@Test
	@DisplayName("P1-7: 手动事务里 query(Class) 能看到本事务未提交的写入")
	void criteriaQuerySeesUncommittedWriteInSameTransaction() {
		seedStandardBooks();

		jpaDao.begin();
		Book b = new Book();
		b.setName("未提交的新书");
		b.setAuthor("旺财");
		b.setPrice(java.math.BigDecimal.valueOf(1));
		b.setStock(1);
		b.setPublished(true);
		jpaDao.persist(b);

		List<Book> found = jpaDao.query(Book.class).eq("author", "旺财").findList();
		assertEquals(1, found.size(), "同一手动事务里 persist 后 CriteriaQueryBuilder 必须能查到（旧实现用另一个连接，查不到）");

		jpaDao.rollback();
		assertTrue(jpaDao.query(Book.class).eq("author", "旺财").findList().isEmpty(), "回滚后不应留下");
	}

	@Test
	@DisplayName("P1-7补充: builder 跨事务复用(上一个事务 commit 后再用)不应碰到已关闭的 EM")
	void builderReusableAfterCommittedTransaction() {
		seedStandardBooks();
		CriteriaQueryBuilder builder = jpaDao.query(Book.class).eq("author", "Bruce");
		jpaDao.begin();
		assertEquals(1, builder.findList().size());
		jpaDao.commit();
		// commit 走 cleanupEntityManager 关掉旧 EM; 第二次使用必须经 holder 现取新 EM,
		// 而不是拿着已关闭的旧引用(独立评审第二轮问题②)
		List<Book> again = builder.findList();
		assertEquals(1, again.size(), "跨事务复用 builder 应正常重开连接查询");
	}

	// ---------- P1-6: 逻辑删除开着，实体没有 deleted 字段 ----------

	@Test
	@DisplayName("P1-6: deleteByPK 对没有 deleted 字段的实体退回物理删除，不再抛『属性不存在』")
	void deleteByPkOnEntityWithoutDeletedFieldFallsBackToPhysicalDelete() {
		inject(jpaDao, "logicalDeleteEnabled", true);
		inject(jpaDao, "logicalDeleteField", "deleted");

		seedEm.getTransaction().begin();
		seedEm.createNativeQuery("insert into shelf(name, create_time, update_time) values ('S1', now(), now())").executeUpdate();
		seedEm.getTransaction().commit();
		Long id = ((Number) seedEm.createNativeQuery("select id from shelf where name = 'S1'").getSingleResult()).longValue();

		jpaDao.begin();
		jpaDao.deleteByPK(Shelf.class, id); // 旧实现: PathElementException: Could not resolve attribute 'deleted'
		jpaDao.commit();

		assertEquals(0, countRows("shelf"), "无 deleted 字段的实体应被物理删除");
	}

	@Test
	@DisplayName("P1-6: 有 deleted 字段的实体仍走逻辑删除（守卫不误伤正常路径）")
	void deleteByPkOnEntityWithDeletedFieldStillLogical() {
		inject(jpaDao, "logicalDeleteEnabled", true);
		inject(jpaDao, "logicalDeleteField", "deleted");

		seedEm.getTransaction().begin();
		seedEm.createNativeQuery("insert into product(name, deleted) values ('P1', 0)").executeUpdate();
		seedEm.getTransaction().commit();
		Long id = ((Number) seedEm.createNativeQuery("select id from product where name = 'P1'").getSingleResult()).longValue();

		jpaDao.begin();
		jpaDao.deleteByPK(Product.class, id);
		jpaDao.commit();

		assertEquals(1, countRows("product"), "物理行应还在");
		Number deleted = (Number) seedEm.createNativeQuery("select deleted from product where id = " + id).getSingleResult();
		assertEquals(1, deleted.intValue(), "deleted 标记应写成 1");
	}

	// ---------- P1-5: findPage 剥离自带 limit 时保留 FOR UPDATE ----------

	@Test
	@DisplayName("P1-5: findPage 剥离 limit 后 FOR UPDATE 行锁子句必须保留")
	void findPageStripsLimitButKeepsForUpdate() {
		seedStandardBooks();
		SqlProbe.enabled = true;
		try {
			jpaDao.query("select * from book where stock > 0 limit 99 for update")
					.resultClass(Book.class)
					.page(1, 2)
					.findPage();
			long withLock = SqlProbe.sqls.stream()
					.filter(s -> s.toLowerCase().contains("for update"))
					.count();
			assertTrue(withLock >= 1,
					"发给数据库的分页查询里必须还有 for update（旧实现把它连同 limit 一起删了）。实际SQL:\n" + SqlProbe.dump());
			long limitKept = SqlProbe.sqls.stream()
					.filter(s -> s.toLowerCase().contains("limit 99"))
					.count();
			assertEquals(0, limitKept, "自带的 limit 99 应已被剥离:\n" + SqlProbe.dump());
		} finally {
			SqlProbe.enabled = false;
		}
	}

	@Test
	@DisplayName("P1-5: 子查询里的 limit 不受影响，外层 limit+for update 正确剥离/保留")
	void nestedLimitUntouchedTopLevelForUpdateKept() {
		seedStandardBooks();
		SqlProbe.enabled = true;
		try {
			jpaDao.query("select * from book where id in (select id from book order by price limit 1) limit 50 for update")
					.resultClass(Book.class)
					.page(1, 2)
					.findPage();
			boolean locked = SqlProbe.sqls.stream().anyMatch(s -> s.toLowerCase().contains("for update"));
			boolean subLimitKept = SqlProbe.sqls.stream().anyMatch(s -> s.toLowerCase().contains("limit 1)"));
			assertTrue(locked, "外层 for update 要保留:\n" + SqlProbe.dump());
			assertTrue(subLimitKept, "子查询里的 limit 1 是业务语义，不能被剥:\n" + SqlProbe.dump());
		} finally {
			SqlProbe.enabled = false;
		}
	}

	@Test
	@DisplayName("P1-5补充: 自带 limit 后跟 union 的 SQL 走分页, union 分支不能被当成 limit 表达式删掉")
	void findPageKeepsUnionBranch() {
		seedStandardBooks();
		SqlProbe.enabled = true;
		try {
			jpaDao.query("select * from book where stock > 1000 limit 10 "
					+ "union select * from book where stock > 0")
					.resultClass(Book.class)
					.page(1, 2)
					.findPage();
			boolean unionKept = SqlProbe.sqls.stream()
					.anyMatch(s2 -> s2.toLowerCase().contains("union"));
			assertTrue(unionKept, "limit 后的 union 子句必须保留(否则少查一半数据且不报错)。实际SQL:\n" + SqlProbe.dump());
		} finally {
			SqlProbe.enabled = false;
		}
	}

	// ---------- P1-8: BaseEntityShowflakeSimple 契约 ----------

	@Test
	@DisplayName("P1-8: Simple 版按类注释承诺只含 id 主键——没有时间列的表也能 persist")
	void showflakeSimpleHasNoTimestampColumns() {
		// 第一步: 常规 persist, 雪花主键生效(用 hbm2ddl 自动建的表)
		Note n1 = new Note();
		n1.setContent("雪花主键");
		jpaDao.begin();
		jpaDao.persist(n1);
		jpaDao.commit();
		assertNotNull(n1.getId(), "雪花主键应生成");
		assertTrue(n1.getId() > 0);

		// 第二步: 类注释宣称"只包含一个id主键, CREATE_TIME, UPDATE_TIME 等都不包含"。
		// 按注释只建 (id, content) 两列的表再 persist——若时间字段还在(缺陷形态),
		// 生成的 insert 带 create_time/update_time 列, 这里会报"列不存在"。
		seedEm.getTransaction().begin();
		seedEm.createNativeQuery("delete from note").executeUpdate();
		seedEm.createNativeQuery("drop table note").executeUpdate();
		seedEm.createNativeQuery("create table note (id bigint primary key, content varchar(200))").executeUpdate();
		seedEm.getTransaction().commit();

		Note n2 = new Note();
		n2.setContent("按注释建的表");
		jpaDao.begin();
		jpaDao.persist(n2);
		jpaDao.commit();

		assertEquals(1, countRows("note"));
	}


	@Test
	@DisplayName("复审问题②: commit 后再 begin 的新事务里复用 builder, 必须还在新事务的连接上(读)")
	void builderReuseAfterReBeginReadsNewTransaction() {
		seedStandardBooks();
		CriteriaQueryBuilder builder = jpaDao.query(Book.class).eq("author", "跨事务");
		jpaDao.begin();
		assertEquals(0, builder.findList().size(), "tx1 里还没有这本书");
		jpaDao.commit(); // cleanupEntityManager 关掉旧 holder; 之后 begin() 开的是全新 holder
		jpaDao.begin(); // tx2
		Book c = new Book();
		c.setName("跨事务新书");
		c.setAuthor("跨事务");
		c.setPrice(java.math.BigDecimal.valueOf(2));
		c.setStock(1);
		c.setPublished(true);
		jpaDao.persist(c);
		assertEquals(1, builder.findList().size(),
				"缺陷形态: builder 攥着过期旧 holder, 终结方法在重建的无事务连接上跑, 看不到 tx2 未提交写入且零报错");
		jpaDao.rollback();
	}

	@Test
	@DisplayName("复审问题②: commit 后再 begin 的新事务里复用 deleteBy builder, execute 必须进新事务(写)")
	void deleteBuilderReuseAfterReBeginExecutesInNewTransaction() {
		seedStandardBooks();
		CriteriaDeleteBuilder db = jpaDao.deleteBy(Book.class).eq("author", "Brian");
		jpaDao.begin();
		jpaDao.commit(); // 空转一轮事务, 让 holder 换代
		jpaDao.begin();
		int n;
		try {
			n = db.execute(); // 缺陷形态: TransactionRequiredException(旧 holder 重建的 EM 上没有事务)
		} catch (jakarta.persistence.TransactionRequiredException e) {
			jpaDao.rollback();
			throw new AssertionError("deleteBy builder 跨 commit 复用后没进新事务: " + e.getMessage(), e);
		}
		jpaDao.commit();
		assertEquals(1, n);
		assertEquals(4, countBooks());
	}

	@Test
	@DisplayName("复审问题③: 顶层 union + 显式排序走分页, ORDER BY 必须落在整条语句末尾且数据库可执行")
	void unionWithExplicitOrderPageExecutes() {
		seedStandardBooks();
		com.awesomecopilot.common.lang.vo.Page page = new com.awesomecopilot.common.lang.vo.Page();
		page.setPageNum(1);
		page.setPageSize(5);
		page.setOrder(new com.awesomecopilot.common.lang.vo.OrderBean("price",
				com.awesomecopilot.common.lang.vo.OrderBean.DIRECTION.ASC));
		// 缺陷形态: ORDER BY 被插进第一个分支和 union 之间, H2 报语法错, findPage 抛 SQLQueryException
		java.util.List<Book> rows = jpaDao.query("select * from book where stock > 1000 limit 10 "
				+ "union select * from book where stock > 0")
				.resultClass(Book.class)
				.page(page)
				.findPage();
		assertEquals(4, rows.size(), "stock>0 的 4 本(stock=0 的那本不算)");
		assertEquals("Clean Code", rows.get(0).getName(), "price 升序第一本 66.00");
	}
	private long countBooks() {
		return countRows("book");
	}

	private long countRows(String table) {
		return ((Number) seedEm.createNativeQuery("select count(*) from " + table).getSingleResult()).longValue();
	}
}
