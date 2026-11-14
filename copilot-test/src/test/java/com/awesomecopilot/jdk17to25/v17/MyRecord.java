package com.awesomecopilot.jdk17to25.v17;

public record MyRecord(String tenentId, String userId) {
	
	public String getTenentUserId() {
		return tenentId + " : " + userId;
	}
}
