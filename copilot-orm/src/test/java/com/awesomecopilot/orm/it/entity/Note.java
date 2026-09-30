package com.awesomecopilot.orm.it.entity;

import com.awesomecopilot.orm.entity.BaseEntityShowflakeSimple;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * 集成测试用实体：验证 BaseEntityShowflakeSimple「只含 id 主键」的契约（评审2 P1-8）。
 *
 * @author Rico Yu
 */
@Entity
@Table(name = "note")
public class Note extends BaseEntityShowflakeSimple {

	@Column(name = "CONTENT")
	private String content;

	public String getContent() {
		return content;
	}

	public void setContent(String content) {
		this.content = content;
	}
}
