package com.awesomecopilot.orm.dao;

import com.awesomecopilot.common.lang.context.ThreadContext;
import com.awesomecopilot.common.lang.vo.OrderBean;
import com.awesomecopilot.common.lang.vo.Orders;
import com.awesomecopilot.common.lang.vo.Page;
import com.awesomecopilot.orm.criteria.JPACriteriaQuery;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.NonUniqueResultException;
import jakarta.persistence.criteria.CriteriaBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public class CriteriaQueryBuilder {
	
	private static final Logger log = LoggerFactory.getLogger(CriteriaQueryBuilder.class);
	
	private final Supplier<EntityManagerHolder> holderRef;

	private CriteriaBuilder criteriaBuilder;
	
	private JPACriteriaQuery jpaCriteriaQuery;
	
	private Class entityClass;

	/** 逻辑删除字段名, null=不过滤(评审报告 P0-7, 由 JpaDao.query(Class) 注入) */
	private final String logicalDeleteField;
	private final Object logicalDeleteNotDeletedValue;

	public CriteriaQueryBuilder(EntityManager entityManager, EntityManagerFactory entityManagerFactory,
	                            Class entityClass) {
		this(entityManager, entityManagerFactory, entityClass, null, null);
	}

	public CriteriaQueryBuilder(EntityManager entityManager, EntityManagerFactory entityManagerFactory,
	                            Class entityClass, String logicalDeleteField, Object logicalDeleteNotDeletedValue) {
		this(fixedHolder(entityManager, entityManagerFactory), entityClass, logicalDeleteField, logicalDeleteNotDeletedValue);
	}

	/**
	 * 评审2 P1-7: 复用外部 EntityManagerHolder(JpaDao 的 ThreadLocal holder)——begin()
	 * 的手动事务开在那个 holder 的连接上; 自建 holder 会另开连接, 既看不到 begin()
	 * 事务里未提交的写入, 与 @Transactional 路径行为也不一致。
	 * <p>
	 * 复审问题②: holder 以 Supplier 传入(每次取当前值)而不是对象快照——commit 后
	 * JpaDao 会换掉 ThreadLocal 里的 holder, 再 begin() 的新事务里复用 builder 若还用
	 * 旧 holder, 终结方法就在重建的无事务连接上查询, 看不到新事务未提交写入且零报错。
	 */
	/** 包一个固定 holder 为 Supplier, 供(用户直接传 EM 的)公开构造器委托用。 */
	private static Supplier<EntityManagerHolder> fixedHolder(
			EntityManager entityManager, EntityManagerFactory entityManagerFactory) {
		EntityManagerHolder holder = new EntityManagerHolder(entityManager, entityManagerFactory);
		return () -> holder;
	}
	
	CriteriaQueryBuilder(Supplier<EntityManagerHolder> holderRef, Class entityClass,
	                     String logicalDeleteField, Object logicalDeleteNotDeletedValue) {

		this.holderRef = holderRef;
		this.entityClass = entityClass;
		this.logicalDeleteField = logicalDeleteField;
		this.logicalDeleteNotDeletedValue = logicalDeleteNotDeletedValue;

		this.criteriaBuilder = em().getCriteriaBuilder();
		this.jpaCriteriaQuery = logicalDeleteField == null
				? JPACriteriaQuery.from(entityClass, em(), false)
				: JPACriteriaQuery.from(entityClass, em(), false, logicalDeleteField, logicalDeleteNotDeletedValue);
	}

	/**
	 * includeDeleted=true 时本次查询放行逻辑删除记录(逃生门, 评审报告 P0-7)。
	 * 需在终结方法(findOne/findList/findPage)之前调用。
	 */
	public CriteriaQueryBuilder includeDeleted(boolean includeDeleted) {
		this.jpaCriteriaQuery.includeDeleted(includeDeleted);
		return this;
	}

	/**
	 * 如果propertyValue为null则查询propertyName为null的记录
	 *
	 * @param propertyName
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder isNull(String propertyName) {
		jpaCriteriaQuery.isNull(propertyName);
		return this;
	}
	
	/**
	 * 如果propertyValue为null则查询propertyName为null的记录
	 *
	 * @param propertyName
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder isNotNull(String propertyName) {
		jpaCriteriaQuery.isNotNull(propertyName);
		return this;
	}
	
	/**
	 * 如果propertyValue为null则忽略这个eq条件
	 *
	 * @param propertyName
	 * @param propertyValue
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder eq(String propertyName, Object propertyValue) {
		if (propertyValue == null) {
			return this;
		} else {
			jpaCriteriaQuery.eq(propertyName, propertyValue);
		}
		return this;
	}
	
	/**
	 * 如果propertyValue为null则忽略这个notEq条件
	 *
	 * @param propertyName
	 * @param propertyValue
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder notEq(String propertyName, Object propertyValue) {
		if (propertyValue == null) {
			return this;
		} else {
			jpaCriteriaQuery.notEq(propertyName, propertyValue);
		}
		return this;
	}
	
	/**
	 * 查询propertyName大于propertyValue
	 * 如果propertyValue为null则忽略这个gt条件
	 *
	 * @param propertyName
	 * @param propertyValue
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder gt(String propertyName, Number propertyValue) {
		if (propertyValue == null) {
			return this;
		} else {
			jpaCriteriaQuery.gt(propertyName, propertyValue);
		}
		return this;
	}
	
	/**
	 * 查询propertyName大于等于propertyValue
	 * 如果propertyValue为null则忽略这个gte条件
	 *
	 * @param propertyName
	 * @param propertyValue
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder ge(String propertyName, Number propertyValue) {
		if (propertyValue == null) {
			return this;
		} else {
			jpaCriteriaQuery.ge(propertyName, propertyValue);
		}
		return this;
	}
	
	/**
	 * 查询propertyName小于等于propertyValue
	 * 如果propertyValue为null则忽略这个gte条件
	 *
	 * @param propertyName
	 * @param propertyValue
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder lt(String propertyName, Number propertyValue) {
		if (propertyValue == null) {
			return this;
		} else {
			jpaCriteriaQuery.lt(propertyName, propertyValue);
		}
		return this;
	}
	
	/**
	 * 查询propertyName小于等于propertyValue
	 * 如果propertyValue为null则忽略这个gte条件
	 *
	 * @param propertyName
	 * @param propertyValue
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder le(String propertyName, Number propertyValue) {
		if (propertyValue == null) {
			return this;
		} else {
			jpaCriteriaQuery.le(propertyName, propertyValue);
		}
		return this;
	}
	
	/**
	 * SQL 中的 like, 如果propertyValue为null则忽略这个like条件
	 *
	 * @param propertyName
	 * @param propertyValue
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder like(String propertyName, Object propertyValue) {
		if (propertyValue == null) {
			return this;
		} else {
			jpaCriteriaQuery.like(propertyName, propertyValue.toString());
		}
		return this;
	}
	
	/**
	 * SQL 中的 in
	 *
	 * @param propertyName
	 * @param values
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder in(String propertyName, Collection<?> values) {
		if (values == null || values.isEmpty()) {
			return this;
		} else {
			jpaCriteriaQuery.in(propertyName, values);
		}
		return this;
	}
	
	/**
	 * SQL 中的 in
	 *
	 * @param propertyName
	 * @param values
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder in(String propertyName, Object... values) {
		// 1. 处理空参数
		if (values == null || values.length == 0) {
			return this;
		}
		
		// 2. 统一转换参数为 List<Object>（兼容 long[] 转换）
		List<Object> finalValues = convertLongArrayIfNeeded(values);
		
		// 3. 空列表直接返回
		if (finalValues.isEmpty()) {
			return this;
		}
		
		// 4. 调用原有逻辑（传入转换后的列表）
		jpaCriteriaQuery.in(propertyName, finalValues);
		return this;
	}
	
	/**
	 * SQL 中的 between
	 *
	 * @param propertyName
	 * @param values
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder between(String propertyName, Object[] values) {
		if (values == null || values.length != 2) {
			return this;
		} else {
			Object begin = values[0];
			Object end = values[1];
			if ((begin instanceof Date) && (end instanceof Date)) {
				jpaCriteriaQuery.between(propertyName, (Date) begin, (Date) end);
				return this;
			}
			if ((begin instanceof Long) && (end instanceof Long)) {
				jpaCriteriaQuery.between(propertyName, (Long) begin, (Long) end);
				return this;
			}
			if ((begin instanceof Integer) && (end instanceof Integer)) {
				jpaCriteriaQuery.between(propertyName, (Integer) begin, (Integer) end);
				return this;
			}
			if ((begin instanceof LocalDateTime) && (end instanceof LocalDateTime)) {
				jpaCriteriaQuery.between(propertyName, (LocalDateTime) begin, (LocalDateTime) end);
				return this;
			}
			log.info("between(propertyName, values) 只支持java.util.Date, java.lang.Long, java.time.LocalDateTime类型");
		}
		return this;
	}
	
	/**
	 * SQL 中的 between
	 *
	 * @param propertyName
	 * @param start
	 * @param end
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder between(String propertyName, Number start, Number end) {
		Number[] range = {start, end};
		return between(propertyName, range);
	}
	
	/**
	 * SQL 中的 between
	 *
	 * @param propertyName
	 * @param start
	 * @param end
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder between(String propertyName, LocalDateTime start, LocalDateTime end) {
		LocalDateTime[] range = {start, end};
		return between(propertyName, range);
	}
	
	/**
	 * SQL 中的 between
	 *
	 * @param propertyName
	 * @param values
	 * @return CriteriaQueryBuilder
	 */
	public CriteriaQueryBuilder between(String propertyName, List<?> values) {
		if (values == null || values.isEmpty() || values.size() != 2) {
			return this;
		} else {
			Object begin = values.get(0);
			Object end = values.get(1);
			if ((begin instanceof Date) && (end instanceof Date)) {
				jpaCriteriaQuery.between(propertyName, (Date) begin, (Date) end);
				return this;
			}
			if ((begin instanceof Long) && (end instanceof Long)) {
				jpaCriteriaQuery.between(propertyName, (Long) begin, (Long) end);
				return this;
			}
			if ((begin instanceof LocalDateTime) && (end instanceof LocalDateTime)) {
				jpaCriteriaQuery.between(propertyName, (LocalDateTime) begin, (LocalDateTime) end);
				return this;
			}
			log.info("between(propertyName, values) 只支持java.util.Date, java.lang.Long, java.time.LocalDateTime类型");
		}
		return this;
	}
	
	public CriteriaQueryBuilder asc(String propertyName) {
		OrderBean order = Orders.asc(propertyName);
		jpaCriteriaQuery.addOrder(order);
		return this;
	}
	
	public CriteriaQueryBuilder limit(Integer limit) {
		// 评审 deleg_d5016c35 N2: 记住调用方自己设的行数, findOne/findUnique
		// 借用终结语义后恢复到这里, 而不是抹成 null(抹 null 会让调用方的限制失效)
		this.callerLimit = limit;
		jpaCriteriaQuery.limit(limit);
		return this;
	}

	/** 调用方显式设置的 limit, 供 findOne/findUnique 用后恢复(N2) */
	private Integer callerLimit;
	
	public CriteriaQueryBuilder desc(String propertyName) {
		OrderBean order = Orders.desc(propertyName);
		jpaCriteriaQuery.addOrder(order);
		return this;
	}
	
	/**
	 * 返回一条数据, 如果查到多条数据，则返回第一条, 不会报错。
	 * SQL 带 1 行限制(fetch first), 不会把命中多条全部加载进内存（评审报告 M-4）。
	 *
	 * @param <T>
	 * @return T
	 */
	public <T> T findOne() {
		try {
			// 独立评审问题②: 终结前刷新 EM 引用——builder 共享 JpaDao 的 holder, holder 里
			// 的 EM 若已随上一个事务 commit 被关闭, get() 会自动重建; 但 JPACriteriaQuery 缓存的
			// 是构造时的旧 EM 引用, 跨事务复用 builder 必须换成现值
			jpaCriteriaQuery.setEntityManager(em());
			jpaCriteriaQuery.limit(1);
			List results = jpaCriteriaQuery.list();
			if (results.isEmpty()) {
				return null;
			}
			return (T) results.get(0);
		} finally {
			// 复位 limit(F3): 终结方法的行数限制不外漏; 恢复到调用方自己设的值(N2)
			jpaCriteriaQuery.limit(callerLimit);
			holderRef.get().closeIfNeeded();
		}
	}

	/**
	 * 返回唯一一条数据(评审报告 M-4 新增): 命中多条抛
	 * {@link NonUniqueResultException}, 把"唯一约束失效"
	 * 显式暴露出来, 不像 findOne 那样悄悄取第一条。SQL 最多取 2 行, 判唯一
	 * 不需要全量加载。
	 *
	 * @param <T>
	 * @return T
	 */
	public <T> T findUnique() {
		try {
			jpaCriteriaQuery.setEntityManager(em()); // 同上(独立评审问题②)
			jpaCriteriaQuery.limit(2);
			List results = jpaCriteriaQuery.list();
			if (results.isEmpty()) {
				return null;
			}
			if (results.size() > 1) {
				throw new NonUniqueResultException(
						"findUnique 条件命中至少 2 条(已截断), 实体: " + entityClass.getName()
								+ "; 若确需多条取一请用 findOne()");
			}
			return (T) results.get(0);
		} finally {
			// 复位 limit(F3): 恢复到调用方自己设的值(N2)
			jpaCriteriaQuery.limit(callerLimit);
			holderRef.get().closeIfNeeded();
		}
	}

	public <T> List<T> findList() {
		try {
			jpaCriteriaQuery.setEntityManager(em()); // 跨事务复用刷新 EM(独立评审问题②)
			return (List<T>) jpaCriteriaQuery.list();
		} finally {
			holderRef.get().closeIfNeeded();
		}
	}
	
	/**
	 * 分页查询
	 *
	 * @param page 分页信息, 查询得到的总页数会更新到page里面
	 * @param <T>
	 * @return List<T>
	 */
	public <T> List<T> findPage(Page page) {
		try {
			jpaCriteriaQuery.setEntityManager(em()); // 跨事务复用刷新 EM(独立评审问题②)
			if (page != null) {
				jpaCriteriaQuery.setPage(page);
				/*
				 * 这边放到ThreadContext里面是为了保证PageResultAspect能从ThreadContext拿到将Page对象并回填到最终返回的Result对象里面
				 * 不为null才填充是因为执行多次查询时, 前一个是分页查询, 后一个不是, 那么后一个查询会把ThreadContext中的page对象给清掉
				 */
				ThreadContext.put("page", page);
			}
			return (List<T>) jpaCriteriaQuery.list();
		} finally {
			holderRef.get().closeIfNeeded();
		}
	}
	
	/**
	 * 分页查询
	 *
	 * @param pageNum  页码从1开始计数
	 * @param pageSize
	 * @param <T>
	 * @return Result<T>
	 */
	public <T> List<T> findPage(int pageNum, int pageSize) {
		try {
			jpaCriteriaQuery.setEntityManager(em()); // 跨事务复用刷新 EM(独立评审问题②)
			Page page = new Page();
			page.setPageNum(pageNum);
			page.setPageSize(pageSize);
			/*
			 * jpaCriteriaQuery.list()方法里面会更新总页数等分页属性
			 * 这边放到ThreadContext里面是方便PageResultAspect将Page对象回填到最终返回的Result对象里面
			 */
			ThreadContext.put("page", page);
			jpaCriteriaQuery.setPage(page);
			return jpaCriteriaQuery.list();
		} finally {
			holderRef.get().closeIfNeeded();
		}
	}

	private EntityManager em() {
		return holderRef.get().get();
	}
	
	// 核心工具方法：判断并转换 long[] 为 Long[]
	private List<Object> convertLongArrayIfNeeded(Object... values) {
		List<Object> list = Arrays.asList(values);
		
		// 遍历参数，检测并转换 long[] 类型的元素
		return list.stream()
				.map(item -> {
					// 判断当前元素是否是 long[] 类型
					if (item instanceof long[]) {
						long[] primitiveArray = (long[]) item;
						// 将 long[] 转换为 Long[]
						return Arrays.stream(primitiveArray)
								.boxed()
								.toArray(Long[]::new);
					}
					// 非 long[] 类型直接返回原对象
					return item;
				})
				// 扁平化处理（如果传入的是数组，拆分为单个元素）
				.flatMap(item -> {
					if (item instanceof Object[]) {
						return Arrays.stream((Object[]) item);
					} else {
						return List.of(item).stream();
					}
				})
				.collect(Collectors.toList());
	}
}