package com.awesomecopilot.orm.dao;

import com.awesomecopilot.orm.predicate.Predicates;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaDelete;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * JPA Criteria API 删除
 * <p/>
 * Copyright: Copyright (c) 2025-03-23 18:30
 * <p/>
 * Company: Sexy Uncle Inc.
 * <p/>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class CriteriaDeleteBuilder {

	private final Supplier<EntityManagerHolder> holderRef;

	private CriteriaBuilder criteriaBuilder;

	private CriteriaDelete delete;

	private Root root;

	private Class entityClass;

	List<Predicate> conditions = new ArrayList<Predicate>();

	/**
	 * 评审2 P1-7: 复用外部 EntityManagerHolder(JpaDao 的 ThreadLocal holder)——begin() 的
	 * 手动事务开在那个 holder 的 EntityManager 上; 本 builder 若自建 holder 会另建连接,
	 * executeUpdate 因所在连接没有事务而抛 TransactionRequiredException。
	 */
	/** 包一个固定 holder 为 Supplier, 供(用户直接传 EM 的)公开构造器委托用。 */
	private static Supplier<EntityManagerHolder> fixedHolder(
			EntityManager entityManager, EntityManagerFactory entityManagerFactory) {
		EntityManagerHolder holder = new EntityManagerHolder(entityManager, entityManagerFactory);
		return () -> holder;
	}
	
	/**
	 * 复审问题②: holder 以 Supplier 传入(每次取当前值)而不是对象快照——JpaDao.commit()
	 * 会把 ThreadLocal 里的 holder 整个换掉, builder 若攥着旧 holder, 下次 begin() 后
	 * 复用就在重建的无事务连接上执行, 读查错连接/写抛 TransactionRequiredException。
	 */
	CriteriaDeleteBuilder(Supplier<EntityManagerHolder> holderRef, Class entityClass) {
		this.holderRef = holderRef;
		this.entityClass = entityClass;
		this.criteriaBuilder = em().getCriteriaBuilder();
		this.delete = criteriaBuilder.createCriteriaDelete(entityClass);
		this.root = delete.from(entityClass);
	}

	public CriteriaDeleteBuilder(EntityManager entityManager, EntityManagerFactory entityManagerFactory,
	                             Class entityClass) {
		this(fixedHolder(entityManager, entityManagerFactory), entityClass);
	}

	public CriteriaDeleteBuilder eq(String propertyName, Object propertyValue) {
		com.awesomecopilot.orm.predicate.Predicate predicate = Predicates.eq(propertyName, propertyValue);
		conditions.add(predicate.toPredicate(criteriaBuilder, root));
		return this;
	}

	/**
	 * 为了传参方便, value的类型设为Object, 实际处理的时候已经通过反射动态判断了是否是
	 * Collection类型, 是否是Long[], 是否是Integer[]等等
	 * @param propertyName
	 * @param values
	 * @return
	 */
	public CriteriaDeleteBuilder in(String propertyName, Object values) {
		com.awesomecopilot.orm.predicate.Predicate predicate = Predicates.inPredicate(propertyName, values);
		conditions.add(predicate.toPredicate(criteriaBuilder, root));
		return this;
	}
	
	public int execute() {
		try {
			delete.where(conditions.toArray(new jakarta.persistence.criteria.Predicate[0]));
			return em().createQuery(delete).executeUpdate();
		} finally {
			holderRef.get().closeIfNeeded();
		}
	}

	private EntityManager em() {
		return holderRef.get().get();
	}
}
