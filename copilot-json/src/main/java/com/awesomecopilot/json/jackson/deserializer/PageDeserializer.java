package com.awesomecopilot.json.jackson.deserializer;

import com.awesomecopilot.common.lang.utils.EnumUtils;
import com.awesomecopilot.common.lang.utils.StringUtils;
import com.awesomecopilot.common.lang.vo.OrderBean;
import com.awesomecopilot.common.lang.vo.OrderBean.DIRECTION;
import com.awesomecopilot.common.lang.vo.Page;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.util.Iterator;

/**
 * <p>
 * Copyright: (C), 2020-09-16 16:50
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
public class PageDeserializer extends StdDeserializer<Page> {

	/**
	 * 分页时传入的SQL排序字段名, 需要防止SQL注入, 去掉一些特殊字符
	 */
	private static final String[] SQL_TRIM_STR = new String[]{" ", "\\(", "\\)", "\\*", "\\\\", "/"};

	public PageDeserializer() {
		this(null);
	}

	public PageDeserializer(Class<?> vc) {
		super(vc);
	}

	@Override
	public Page deserialize(JsonParser jp, DeserializationContext ctxt) throws JacksonException {
		JsonNode pageNode = ctxt.readTree(jp);

		if (!pageNode.isObject()) {
			return ctxt.reportInputMismatch(Page.class,
					"Page must be a JSON object, got " + pageNode.getNodeType());
		}

		/*
		 * 这两个属性是必须要的, 如果为提供的话, 直接返回null
		 *
		 * currentPage 等价于 pageNum
		 */
		JsonNode currentPageNode = pageNode.get("currentPage");
		if (currentPageNode == null) {
			currentPageNode = pageNode.get("pageNum");
		}
		JsonNode pageSizeNode = pageNode.get("pageSize");
		if (currentPageNode == null || pageSizeNode == null) {
			return null;
		}

		if (!currentPageNode.isNumber()) {
			return ctxt.reportInputMismatch(Page.class,
					"pageNum must be a number, got " + currentPageNode.getNodeType());
		}
		if (!pageSizeNode.isNumber()) {
			return ctxt.reportInputMismatch(Page.class,
					"pageSize must be a number, got " + pageSizeNode.getNodeType());
		}

		Page page = new Page();
		page.setPageNum(currentPageNode.intValue());
		page.setPageSize(pageSizeNode.intValue());

		JsonNode pagingIgnoreNode = pageNode.get("pagingIgnore");
		if (pagingIgnoreNode != null) {
			page.setPagingIgnore(pagingIgnoreNode.booleanValue());
		}

		/*
		 * {
		 *   "search":"HTTP规则",
		 *   "page": {
		 *     "currentPage": 1,
		 *     "pageSize": 10,
		 *     "order": {
		 *       "orderBy": "-create_time",
		 *       "direction": "ASC"
		 *     },
		 *     "sorts": ["-datatime"]
		 *   }
		 * }
		 *
		 * 处理order方式排序 — 与 sorts 共用同一清洗链 (trimAll + trimQuote),
		 * 避免两条排序入口防护强度不对称。order 写入 page.order, sorts 写入 page.orders,
		 * 两者独立不互斥; 同时传时 order 在前、sorts 追加在后。
		 */
		JsonNode orderNode = pageNode.get("order");
		if (orderNode != null) {
			if (!orderNode.isObject()) {
				return ctxt.reportInputMismatch(Page.class,
						"page.order must be a JSON object, got " + orderNode.getNodeType());
			}
			OrderBean order = parseOrderBean(orderNode, ctxt);
			page.setOrder(order);
		}

		/*
		 * 处理page对象里面的 sorts: ["-create_time"] 这种形式的排序
		 */
		JsonNode sortsNode = pageNode.get("sorts");
		if (sortsNode != null) {
			if (sortsNode.isArray()) {
				Iterator<JsonNode> it = sortsNode.iterator();
				while (it.hasNext()) {
					JsonNode next = it.next();
					String text = next.textValue();
					if (text == null) {
						return ctxt.reportInputMismatch(Page.class,
								"sorts elements must be strings, got " + next.getNodeType());
					}
					addOrder(page, StringUtils.trimAll(text, SQL_TRIM_STR));
				}
			} else {
				String text = sortsNode.textValue();
				if (text != null) {
					addOrder(page, StringUtils.trimAll(text, SQL_TRIM_STR));
				}
			}
		}

		return page;
	}

	private OrderBean parseOrderBean(JsonNode orderNode, DeserializationContext ctxt) throws JacksonException {
		JsonNode orderByNode = orderNode.get("orderBy");
		if (orderByNode == null || !orderByNode.isTextual()) {
			return ctxt.reportInputMismatch(OrderBean.class,
					"page.order.orderBy is required and must be a string");
		}
		String orderBy = StringUtils.trimQuote(
				StringUtils.trimAll(orderByNode.textValue(), SQL_TRIM_STR));

		String direction = "ASC";
		JsonNode directionNode = orderNode.get("direction");
		if (directionNode != null) {
			String dirText = directionNode.textValue();
			if (dirText == null) {
				return ctxt.reportInputMismatch(OrderBean.class,
						"page.order.direction must be a string");
			}
			DIRECTION dir = (DIRECTION) EnumUtils.lookupEnum(DIRECTION.class, dirText);
			if (dir == null) {
				return ctxt.reportInputMismatch(DIRECTION.class,
						"invalid direction value '%s' for page.order, expected ASC or DESC", dirText);
			}
			direction = dir.name();
		}

		return new OrderBean(orderBy, DIRECTION.valueOf(direction));
	}

	private void addOrder(Page page, String orderBy) {
		orderBy = StringUtils.trimQuote(orderBy);
		String direction;
		if (orderBy != null && orderBy.startsWith("-")) {
			orderBy = orderBy.substring(1);
			direction = "DESC";
		} else {
			direction = "ASC";
		}

		page.getOrders().add(new OrderBean(orderBy, DIRECTION.valueOf(direction)));
	}
}
