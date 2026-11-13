package com.awesomecopilot.zookeeper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class ZookeeperClientTest {
	
	private ZookeeperClient zookeeperClient;
	
	@BeforeEach
	public void setup() {
		zookeeperClient = ZookeeperClient.initialize("localhost:2181", 4000);
	}
	
	@Test
	public void testCreateEphemeral() {
		String value = zookeeperClient.createEphemeral("/com/copilot");
		System.out.println(value);
	}
	
	@Test
	public void testCreateEphemeralWithValue() {
		String value = zookeeperClient.createEphemeral("/sishuok/mutexlock/currentLock", "server1");
		System.out.println(value);
	}
	
	@Test
	public void testCreatePersistent() {
		String value = zookeeperClient.createPersistent("/com/copilot");
		System.out.println(value);
	}
	
	@Test
	public void testCreatePersistentWithValue() {
		String value = zookeeperClient.createPersistent("/com/copilot", "handsome");
		System.out.println(value);
	}

	@Test
	public void testRmr() {
		zookeeperClient.rmr("/com");
	}
	
	@Test
	public void testDelete() {
		zookeeperClient.delete("/cc");
	}
}
