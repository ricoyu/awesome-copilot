package com.awesomecopilot.orm.criteria;

import com.awesomecopilot.common.lang.context.ThreadContext;
import com.awesomecopilot.common.lang.vo.OrderBean;
import com.awesomecopilot.common.lang.vo.OrderBean.DIRECTION;
import com.awesomecopilot.common.lang.vo.Page;
import com.awesomecopilot.orm.exception.JPACriteriaQueryException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaBuilder.In;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static java.util.Objects.requireNonNull;

public class JPACriteriaQuery<T> implements Serializable {

	private static final long serialVersionUID = 5064932771068929342L;

	private static final String HINT_QUERY_CACHE = "org.hibernate.cacheable";

	private static final Logger logger = LoggerFactory.getLogger(JPACriteriaQuery.class);

	private EntityManager entityManager;
	
	private Integer limit;
	/**
	 *  要查询的对象
	 */
	private Class<T> clazz;

	// 查询条件
	private Root<T> root;

	/**
	 * count查询要跟主查询分开, 不然会报错
	 * java.lang.IllegalArgumentException: Already registered a copy: SqmBasicValuedSimplePath(com.awesomecopilot.tidb.copilot.entity.Employee(1225998227700).username)
	 */
	private Root<T> countRoot;

	private List<Predicate> predicates;

	/**
	 * count查询要跟主查询分开, 不然会报错
	 * java.lang.IllegalArgumentException: Already registered a copy: SqmBasicValuedSimplePath(com.awesomecopilot.tidb.copilot.entity.Employee(1225998227700).username)
	 */
	private List<Predicate> countPredicates;

	private Map<String, Object> queryHints = new HashMap<>();

	private CriteriaQuery<T> criteriaQuery;

	/**
	 * count查询要跟主查询分开, 不然会报错
	 * java.lang.IllegalArgumentException: Already registered a copy: SqmBasicValuedSimplePath(com.awesomecopilot.tidb.copilot.entity.Employee(1225998227700).username)
	 */
	private CriteriaQuery<Long> countQuery;

	private CriteriaBuilder criteriaBuilder;

	/**
	 * 逻辑删除统一过滤(评审报告 P0-7): 非 null 时 list()/分页count 在
	 * fillUpCriterias 执行期用本查询自己的 criteriaBuilder 追加该谓词。
	 * 只传字段名+值不传 Predicate, 避免跨 EntityManager 造谓词的未定义行为。
	 */
	private String logicalDeleteField;
	private Object logicalDeleteNotDeletedValue;
	/** true 时即使配置了逻辑删除过滤也不追加(includeDeleted 逃生门) */
	private boolean includeDeleted = false;

	// 排序方式列表
	private List<Order> orders;

	private String projection;

	private String groupBy;

	private Page page;

	private JPACriteriaQuery() {
	}

	private JPACriteriaQuery(Class<T> clazz, EntityManager entityManager) {
		this.clazz = clazz;
		this.entityManager = entityManager;
		this.criteriaBuilder = this.entityManager.getCriteriaBuilder();
		this.criteriaQuery = criteriaBuilder.createQuery(this.clazz);
		this.countQuery = criteriaBuilder.createQuery(Long.class);
		this.root = criteriaQuery.from(this.clazz);
		this.countRoot = countQuery.from(this.clazz);
		this.predicates = new ArrayList<Predicate>();
		this.countPredicates = new ArrayList<Predicate>();
		this.orders = new ArrayList<Order>();
	}

	/**
	 * 通过类创建查询条件
	 * @param clazz
	 * @param entityManager
	 * @param useQueryCache
	 * @return
	 */
	public static <T> JPACriteriaQuery<T> from(Class<T> clazz, EntityManager entityManager, boolean useQueryCache) {
		return from(clazz, entityManager, useQueryCache, null, null);
	}

	/**
	 * @param logicalDeleteField       逻辑删除字段名, null=该实体不参与过滤
	 * @param logicalDeleteNotDeletedValue 未删除标记值(按字段类型推导: Boolean→false, Integer→0)
	 */
	public static <T> JPACriteriaQuery<T> from(Class<T> clazz, EntityManager entityManager, boolean useQueryCache,
	                                           String logicalDeleteField, Object logicalDeleteNotDeletedValue) {
		JPACriteriaQuery<T> jpaCriteriaQuery = new JPACriteriaQuery<T>(clazz, entityManager);
		jpaCriteriaQuery.logicalDeleteField = logicalDeleteField;
		jpaCriteriaQuery.logicalDeleteNotDeletedValue = logicalDeleteNotDeletedValue;
		if (useQueryCache) {
			jpaCriteriaQuery.setHint(HINT_QUERY_CACHE, true);
		}
		return jpaCriteriaQuery;
	}

	/**
	 * includeDeleted 逃生门: true 时本次查询不追加逻辑删除过滤
	 */
	public JPACriteriaQuery<T> includeDeleted(boolean includeDeleted) {
		this.includeDeleted = includeDeleted;
		return this;
	}

	/**
	 * 相等（builder 链语义，评审2 P2-4）：value 为 null 或空串时<b>本条条件整条跳过</b>，
	 * 等于没加这个过滤（表单里“用户没填”的常见写法）。想查“字段为 NULL”请显式调 {@link #isNull(String)}；
	 * 按空串做等值过滤做不到，这是有意设计，两条链的差异见 {@link com.awesomecopilot.orm.predicate.Predicates#eq}。
	 *
	 * @param propertyName
	 * @param value
	 * @return
	 */
	public JPACriteriaQuery<T> eq(String propertyName, Object value) {
		if (isNullOrEmpty(value)) {
			return this;
		}
		this.predicates.add(criteriaBuilder.equal(root.get(propertyName), value));
		this.countPredicates.add(criteriaBuilder.equal(countRoot.get(propertyName), value));
		return this;
	}
	
	/**
	 * 限制取几条记录; 传 null 清除(评审 deleg_df7e37a8 F3)。
	 * findOne/findUnique 这类终结方法用完必须复位, 否则同一 builder/查询实例
	 * 后续 findList() 会被残留的 limit(1) 污染成只返回 1 条。
	 */
	public JPACriteriaQuery<T> limit(Integer limit) {
		this.limit = limit;
		return this;
	}

	public JPACriteriaQuery<T> isNull(String propertyName) {
		this.predicates.add(criteriaBuilder.isNull(root.get(propertyName)));
		this.countPredicates.add(criteriaBuilder.isNull(countRoot.get(propertyName)));
		return this;
	}

	public JPACriteriaQuery<T> isNotNull(String propertyName) {
		this.predicates.add(criteriaBuilder.isNotNull(root.get(propertyName)));
		this.countPredicates.add(criteriaBuilder.isNotNull(countRoot.get(propertyName)));
		return this;
	}

	public JPACriteriaQuery<T> notEq(String propertyName, Object value) {
		if (isNullOrEmpty(value)) {
			return this;
		}
		this.predicates.add(criteriaBuilder.notEqual(root.get(propertyName), value));
		this.countPredicates.add(criteriaBuilder.notEqual(countRoot.get(propertyName), value));
		return this;
	}

	/**
	 * not in
	 *
	 * @param propertyName 属性名称
	 * @param value 值集合
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	public JPACriteriaQuery<T> notIn(String propertyName, Collection<?> value) {
		if ((value == null) || (value.size() == 0)) {
			return this;
		}
		Iterator<?> iterator = value.iterator();
		In in = criteriaBuilder.in(root.get(propertyName));
		In countIn = criteriaBuilder.in(countRoot.get(propertyName));
		while (iterator.hasNext()) {
			Object next = iterator.next();
			in.value(next);
			countIn.value(next);
		}
		this.predicates.add(criteriaBuilder.not(in));
		this.countPredicates.add(criteriaBuilder.not(countIn));
		return this;
	}

	/**
	 * 模糊匹配
	 *
	 * @param propertyName 属性名称
	 * @param value 属性值
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	public JPACriteriaQuery<T> like(String propertyName, String value) {
		if (isNullOrEmpty(value)) {
			return this;
		}
		if (value.indexOf("%") < 0) {
			value = "%" + value + "%";
		}
		this.predicates.add(criteriaBuilder.like((Expression) root.get(propertyName), value));
		this.countPredicates.add(criteriaBuilder.like((Expression) countRoot.get(propertyName), value));
		return this;
	}

	/**
	 * 模糊匹配，不区分大小写
	 *
	 * @param propertyName
	 * @param value
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	public JPACriteriaQuery<T> ilike(String propertyName, String value) {
		if (isNullOrEmpty(value)) {
			return this;
		}
		value = value.toUpperCase();
		if (value.indexOf("%") < 0) {
			value = "%" + value.toUpperCase() + "%";
		}
		this.predicates.add(criteriaBuilder.like(criteriaBuilder.upper((Expression) root.get(propertyName)), value));
		this.countPredicates.add(criteriaBuilder.like(criteriaBuilder.upper((Expression) countRoot.get(propertyName)), value));
		return this;
	}

	/**
	 * 时间区间查询
	 *
	 * @param propertyName 属性名称
	 * @param begin 属性起始值
	 * @param end 属性结束值
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	public JPACriteriaQuery<T> between(String propertyName, Date begin, Date end) {
		if (!isNullOrEmpty(begin) && !isNullOrEmpty(end)) {
			this.predicates.add(criteriaBuilder.between((Expression) root.get(propertyName), begin, end));
			this.countPredicates.add(criteriaBuilder.between((Expression) countRoot.get(propertyName), begin, end));
		}

		return this;
	}

	public JPACriteriaQuery<T> between(String propertyName, LocalDateTime begin, LocalDateTime end) {
		if (!isNullOrEmpty(begin) && !isNullOrEmpty(end)) {
			this.predicates.add(criteriaBuilder.between((Expression) root.get(propertyName), begin, end));
			this.countPredicates.add(criteriaBuilder.between((Expression) countRoot.get(propertyName), begin, end));
		}

		return this;
	}

	public JPACriteriaQuery<T> between(String propertyName, Long begin, Long end) {
		if (!(isNullOrEmpty(begin)) && !(isNullOrEmpty(end))) {
			this.predicates.add(criteriaBuilder.between((Expression) root.get(propertyName), begin, end));
			this.countPredicates.add(criteriaBuilder.between((Expression) countRoot.get(propertyName), begin, end));
		}

		return this;
	}

	public JPACriteriaQuery<T> between(String propertyName, Integer begin, Integer end) {
		if (!(isNullOrEmpty(begin)) && !(isNullOrEmpty(end))) {
			this.predicates.add(criteriaBuilder.between((Expression) root.get(propertyName), begin, end));
			this.countPredicates.add(criteriaBuilder.between((Expression) countRoot.get(propertyName), begin, end));
		}

		return this;
	}

	/**
	 * 小于等于
	 *
	 * @param propertyName 属性名称
	 * @param value 属性值
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	public JPACriteriaQuery<T> le(String propertyName, Number value) {
		if (isNullOrEmpty(value)) {
			return this;
		}
		this.predicates.add(criteriaBuilder.le((Expression) root.get(propertyName), value));
		this.countPredicates.add(criteriaBuilder.le((Expression) countRoot.get(propertyName), value));
		return this;
	}

	/**
	 * 小于
	 *
	 * @param propertyName 属性名称
	 * @param value 属性值
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	public JPACriteriaQuery<T> lt(String propertyName, Number value) {
		if (isNullOrEmpty(value)) {
			return this;
		}
		this.predicates.add(criteriaBuilder.lt((Expression) root.get(propertyName), value));
		this.countPredicates.add(criteriaBuilder.lt((Expression) countRoot.get(propertyName), value));
		return this;
	}

	/**
	 * 大于等于
	 *
	 * @param propertyName 属性名称
	 * @param value 属性值
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	public JPACriteriaQuery<T> ge(String propertyName, Number value) {
		if (isNullOrEmpty(value)) {
			return this;
		}
		this.predicates.add(criteriaBuilder.ge((Expression) root.get(propertyName), value));
		this.countPredicates.add(criteriaBuilder.ge((Expression) countRoot.get(propertyName), value));
		return this;
	}

	/**
	 * 大于
	 *
	 * @param propertyName 属性名称
	 * @param value 属性值
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	public JPACriteriaQuery<T> gt(String propertyName, Number value) {
		if (isNullOrEmpty(value)) {
			return this;
		}
		this.predicates.add(criteriaBuilder.gt((Expression) root.get(propertyName), value));
		this.countPredicates.add(criteriaBuilder.gt((Expression) countRoot.get(propertyName), value));
		return this;
	}

	/**
	 * 大于等于
	 *
	 * @param propertyName 属性名称
	 * @param value 属性值
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	public JPACriteriaQuery<T> gte(String propertyName, Number value) {
		if (isNullOrEmpty(value)) {
			return this;
		}
		this.predicates.add(criteriaBuilder.ge((Expression) root.get(propertyName), value));
		this.countPredicates.add(criteriaBuilder.ge((Expression) countRoot.get(propertyName), value));
		return this;
	}

	/**
	 * in
	 *
	 * @param propertyName 属性名称
	 * @param values       值集合
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	public JPACriteriaQuery<T> in(String propertyName, Collection<?> values) {
		if ((values == null) || (values.size() == 0)) {
			return this;
		}
		Iterator<?> iterator = values.iterator();
		In in = criteriaBuilder.in(root.get(propertyName));
		In countIn = criteriaBuilder.in(countRoot.get(propertyName));
		while (iterator.hasNext()) {
			Object next = iterator.next();
			in.value(next);
			countIn.value(next);
		}
		this.predicates.add(in);
		this.countPredicates.add(countIn);
		return this;
	}

	/**
	 * 创建查询条件
	 *
	 * @return JPA离线查询
	 */
	public CriteriaQuery<T> fillUpCriterias() {
		criteriaQuery.select(root).where(allPredicates(predicates, root));
		if (!isNullOrEmpty(groupBy)) {
			criteriaQuery.groupBy(root.get(groupBy));
		}
		if (this.orders != null && orders.size() != 0) {
			criteriaQuery.orderBy(orders);
		}
		return criteriaQuery;
	}

	/**
	 * 在已有排序的末尾追加当前排序
	 *
	 * @param orderBean
	 */
	public JPACriteriaQuery<T> addOrder(OrderBean orderBean) {
		if (orderBean == null) {
			logger.warn("orderBean is null, ignore order!");
			return this;
		}
		if (orderBean.getDirection() == null || orderBean.getOrderBy() == null) {
			logger.warn("No order by property or order direction is set, ignore order!");
			return this;
		}

		if (this.orders == null)
			this.orders = new ArrayList<Order>();

		if (orderBean.getDirection() == DIRECTION.ASC) {
			this.orders.add(criteriaBuilder.asc(root.get(orderBean.getOrderBy())));
		} else if (orderBean.getDirection() == DIRECTION.DESC) {
			this.orders.add(criteriaBuilder.desc(root.get(orderBean.getOrderBy())));
		}
		return this;
	}

	public JPACriteriaQuery<T> addOrders(OrderBean... orders) {
		if (orders != null && orders.length > 0) {
			for (int i = 0; i < orders.length; i++) {
				addOrder(orders[i]);
			}
		}
		return this;
	}

	public JPACriteriaQuery<T> addOrders(List<OrderBean> orders) {
		orders.forEach(o -> addOrder(o));
		return this;
	}

	public JPACriteriaQuery<T> distinct(boolean distinct) {
		criteriaQuery.distinct(distinct);
		return this;
	}

	/**
	 * 先清空所有排序，再添加当前排序
	 *
	 * @param order
	 */
	public JPACriteriaQuery<T> setOrder(OrderBean order) {
		if (order == null) {
			return this;
		}
		this.orders = new ArrayList<>();
		addOrder(order);
		return this;
	}

	public Class<T> getModelClass() {
		return this.clazz;
	}

	public String getProjection() {
		return this.projection;
	}

	public void setProjection(String projection) {
		this.projection = projection;
	}

	public Class<T> getClazz() {
		return this.clazz;
	}

	public List<Order> getOrders() {
		return orders;
	}

	public void setOrders(List<Order> orders) {
		this.orders = orders;
	}

	public EntityManager getEntityManager() {
		return this.entityManager;
	}

	public void setEntityManager(EntityManager em) {
		this.entityManager = em;
	}

	public Root<T> getFrom() {
		return root;
	}

	public Root<T> getRoot() {
		return root;
	}

	public List<Predicate> getPredicates() {
		return predicates;
	}

	public void setPredicates(List<Predicate> predicates) {
		this.predicates = predicates;
	}

	public CriteriaQuery<T> getCriteriaQuery() {
		return criteriaQuery;
	}

	public CriteriaBuilder getCriteriaBuilder() {
		return criteriaBuilder;
	}

	public String getGroupBy() {
		return groupBy;
	}

	public void setGroupBy(String groupBy) {
		// 评审 deleg_df7e37a8 F6: groupBy 只作用于主查询, 分页 count 不带 groupBy
		// ——分组查询 + findPage 同用时 totalCount 是行数而非组数。全模块当前无
		// groupBy+分页 调用点, 暂不实现组数 count(需子查询包裹); 组合使用前须知晓此限制。
		this.groupBy = groupBy;
	}

	/**
	 * 关联集合上按属性 like 过滤(评审报告 I-10 配套 API)。
	 * <p>
	 * 一对多集合 join 会让 SQL 行倍增(一个主表记录匹配 N 条子表记录出现 N 行),
	 * 所以此方法同步做三件事: ①主查询与 count 查询<b>各自</b>创建 join 并添加条件
	 * (Predicate 不能跨查询复用, 复用会报 Already registered a copy——本类字段区
	 * 的 countPredicates 注释就是历史教训); ②主查询实体去重(distinct);
	 * ③分页 count 改用 countDistinct(见 list()), 保证 totalCount 与列表条数一致。
	 * <p>
	 * 注意(评审 deleg_df7e37a8 F7): join 为 INNER 语义——没有任何匹配子行的父
	 * 会被整行排除; 需要 LEFT JOIN"可选子集过滤"语义请另用 root.join(..., LEFT)
	 * 手工构造。value 已含 % 时不再包装。
	 *
	 * @param association  主实体上的集合属性名(如 "items")
	 * @param propertyName 关联实体上的属性名(如 "name")
	 * @param value        like 值, 不含 % 时自动加 %value%
	 */
	public JPACriteriaQuery<T> joinLike(String association, String propertyName, String value) {
		if (isNullOrEmpty(value)) {
			return this;
		}
		if (value.indexOf("%") < 0) {
			value = "%" + value + "%";
		}
		this.predicates.add(criteriaBuilder.like((Expression) root.join(association).get(propertyName), value));
		this.countPredicates.add(criteriaBuilder.like((Expression) countRoot.join(association).get(propertyName), value));
		// 行倍增由主查询 distinct 去重, count 侧在 list() 里同步走 countDistinct
		this.criteriaQuery.distinct(true);
		return this;
	}

	/**
	 * 别看这个方法名是list(), 分页查询也是走这个方法哦
	 * @return
	 */
	public List<T> list() {
		TypedQuery<T> query = entityManager.createQuery(fillUpCriterias());
		if (page != null) {
			query.setFirstResult(page.getFirstResult())
					.setMaxResults(page.getMaxResults());

			// 获取总记录数
			countQuery.where(allPredicates(countPredicates, countRoot));
			// 设置SELECT子句（COUNT）。评审报告 I-10: 主查询 distinct(含 joinLike 自动加的
			// 去重)时 count 必须用 countDistinct, 否则按 join 后物理行统计, totalCount 偏大、页数算错。
			if (criteriaQuery.isDistinct()) {
				countQuery.select(criteriaBuilder.countDistinct(countRoot));
			} else {
				countQuery.select(criteriaBuilder.count(countRoot));
			}

			// 7. 执行查询并返回结果
			Long totalCount = entityManager.createQuery(countQuery).getSingleResult();
			page.setTotalCount(totalCount.intValue());
		}
		if (limit != null) {
			query.setMaxResults(limit);
		}
		if (!queryHints.isEmpty()) {
			for (String hintName : queryHints.keySet()) {
				query.setHint(hintName, queryHints.get(hintName));
			}
		}

		/*
		 * 这边放到ThreadContext里面是为了保证PageResultAspect能从ThreadContext拿到将Page对象并回填到最终返回的Result对象里面
		 * 不为null才填充是因为执行多次查询时, 前一个是分页查询, 后一个不是, 那么后一个查询会把ThreadContext中的page对象给清掉
		 */
		if (page != null) {
			ThreadContext.put("page", page);
		}

		try {
			return query.getResultList();
		} catch (Throwable e) {
			logger.error("Error executing JPA criteria query for entity: " + clazz.getSimpleName(), e);
			throw new JPACriteriaQueryException(e);
		}
	}

	/**
	 * 业务谓词 + 逻辑删除谓词(未设 includeDeleted 且配置了过滤时)合并。
	 * 逻辑删除谓词在这里用本查询自己的 builder/root 现造, 保证同一 EntityManager 会话内合法。
	 */
	private Predicate[] allPredicates(List<Predicate> businessPredicates, Root<?> targetRoot) {
		List<Predicate> all = new ArrayList<>(businessPredicates);
		if (logicalDeleteField != null && !includeDeleted) {
			all.add(criteriaBuilder.equal(targetRoot.get(logicalDeleteField), logicalDeleteNotDeletedValue));
		}
		return all.toArray(new Predicate[0]);
	}

	private boolean isNullOrEmpty(Object value) {
		if (value == null) {
			return true;
		}
		if (value instanceof String) {
			return "".equals(((String) value).trim());
		}
		return false;
	}

	public Page getPage() {
		return page;
	}

	public JPACriteriaQuery<T> setPage(Page page) {
		this.page = page;
		if (page.getOrder() != null) {
			this.addOrder(page.getOrder());
		}
		return this;
	}

	public JPACriteriaQuery<T> setHint(String hintName, Object value) {
		requireNonNull(hintName, "老铁, hintName不可以为null哦");
		queryHints.put(hintName, value);
		return this;
	}

}
