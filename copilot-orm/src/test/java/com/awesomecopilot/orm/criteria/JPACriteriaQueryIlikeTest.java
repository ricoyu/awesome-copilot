package com.awesomecopilot.orm.criteria;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ilike 模式串大小写回归（评审2 P2-6，独立评审 M2 登记）：
 * 列侧走了 upper()，模式侧也必须转大写——包括调用方自己带 % 的模式串
 * （旧实现只对"补 % 的分支"转大写，`ilike("name", "Jo%")` 模式原样发送，永远匹配不中）。
 * <p>
 * 这里断言的是行为后果（发给 CriteriaBuilder.like 的模式串内容），不测内部实现步骤。
 */
@SuppressWarnings({"rawtypes", "unchecked"})
class JPACriteriaQueryIlikeTest {

	private CriteriaBuilder cb;
	private JPACriteriaQuery<Object> query;

	@BeforeEach
	void setUp() {
		EntityManager em = mock(EntityManager.class);
		cb = mock(CriteriaBuilder.class);
		CriteriaQuery cq = mock(CriteriaQuery.class);
		CriteriaQuery countCq = mock(CriteriaQuery.class);
		Root root = mock(Root.class);
		Root countRoot = mock(Root.class);
		when(em.getCriteriaBuilder()).thenReturn(cb);
		when(cb.createQuery(Object.class)).thenReturn(cq);
		when(cb.createQuery(Long.class)).thenReturn(countCq);
		when(cq.from(Object.class)).thenReturn(root);
		when(countCq.from(Object.class)).thenReturn(countRoot);
		when(root.get("name")).thenReturn(mock(jakarta.persistence.criteria.Path.class));
		when(countRoot.get("name")).thenReturn(mock(jakarta.persistence.criteria.Path.class));
		when(cb.upper(any(Expression.class))).thenReturn(mock(Expression.class));
		when(cb.like(any(Expression.class), eq((String) null))).thenReturn(mock(Predicate.class));
		when(cb.like(any(Expression.class), any(String.class))).thenReturn(mock(Predicate.class));
		query = JPACriteriaQuery.from(Object.class, em, false);
	}

	@Test
	@DisplayName("P2-6: 模式串自带 %, 发给 like 的模式也要转大写")
	void patternWithPercentIsUpperCased() {
		query.ilike("name", "Jo%");
		ArgumentCaptor<String> pattern = ArgumentCaptor.forClass(String.class);
		// 主查询与 count 查询各调一次 like, 两次的模式串都必须转大写
		verify(cb, times(2)).like(any(Expression.class), pattern.capture());
		for (String p : pattern.getAllValues()) {
			assertEquals("JO%", p, "列侧 upper() 了, 模式侧必须同步转大写, 否则永远匹配不中");
		}
	}

	@Test
	@DisplayName("P2-6: 模式串不带 % 时补 % 并转大写(原有行为不退化)")
	void patternWithoutPercentStillUpperCased() {
		query.ilike("name", "bruce");
		ArgumentCaptor<String> pattern = ArgumentCaptor.forClass(String.class);
		verify(cb, times(2)).like(any(Expression.class), pattern.capture());
		for (String p : pattern.getAllValues()) {
			assertEquals("%BRUCE%", p);
		}
	}
}
