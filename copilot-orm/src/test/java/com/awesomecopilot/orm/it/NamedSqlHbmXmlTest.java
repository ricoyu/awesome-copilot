package com.awesomecopilot.orm.it;

import com.awesomecopilot.orm.it.entity.Book;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * named-sql XML(hbm &lt;sql-query&gt;)链路回归测试。
 * <p>
 * 资源形态与生产工程的 src/main/resources/named-sql/*.hbm.xml 一致(见 book_namedsql.hbm.xml),
 * 通过 orm-test PU 的 &lt;mapping-file&gt; 注册。覆盖 Hibernate 7.2.1 下三段链路:
 * <ol>
 *   <li>hbm XML 命名原生 SQL 被 SessionFactory 装载(createNamedQuery 不抛 NotFound)</li>
 *   <li>JpaDao.findList(queryName, ...) 经 NamedQueryUtils 取回 :name 占位符原文(Velocity 渲染前提)</li>
 *   <li>ValueHandlerResultTransformer 行转对象: BigDecimal / Boolean / LocalDateTime 等字段正确填充</li>
 * </ol>
 *
 * @author Rico Yu
 */
public class NamedSqlHbmXmlTest extends AbstractOrmIntegrationTest {

	@Test
	@DisplayName("hbm XML named-sql 带参查询, transformer 字段转换正确")
	void findListFromXmlNamedQuery() {
		seedStandardBooks();
		Map<String, Object> params = new HashMap<>();
		params.put("name", "Clean Code");

		List<Book> result = jpaDao.findList("Book.findByNameViaXml", params, Book.class);

		assertEquals(1, result.size());
		Book book = result.get(0);
		assertEquals("Robert", book.getAuthor());
		assertEquals(new BigDecimal("66.00"), book.getPrice());
		assertTrue(book.getPublished());
		assertNotNull(book.getPublishDate());
	}

	@Test
	@DisplayName("hbm XML named-sql 无参查询保持 SQL 排序, 全量转换")
	void findListFromXmlWithoutParam() {
		seedStandardBooks();

		// findPublishedViaXml: published = true 按 price 升序; 5 本中 4 本已出版, 66 元排第一
		List<Book> published = jpaDao.findList("Book.findPublishedViaXml", new HashMap<>(), Book.class);

		assertEquals(4, published.size());
		assertEquals("Clean Code", published.get(0).getName());
	}
}
