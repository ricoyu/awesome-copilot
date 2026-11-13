package com.awesomecopilot.sentinel;

import com.awesomecopilot.common.lang.concurrent.CopilotExecutors;
import com.awesomecopilot.common.lang.utils.DateUtils;
import com.awesomecopilot.networking.utils.HttpUtils;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;

import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * <p>
 * Copyright: (C), 2023-03-18 20:11
 * <p>
 * <p>
 * Company: Sexy Uncle Inc.
 *
 * @author Rico Yu ricoyu520@gmail.com
 * @version 1.0
 */
@Slf4j
public class SentinelTest {
	
	/**
	 * 测试流控模式: 关联
	 */
	@Test
	public void testRelateRule() {
		ExecutorService executor = CopilotExecutors.of("order-pool")
				.corePoolSize(8)
				.maxPoolSize(18)
				.build();
		
		CountDownLatch countDownLatch = new CountDownLatch(100);
		for (int i = 0; i < 100; i++) {
			executor.execute(() -> {
				try {
					Object response = HttpUtils.post("http://localhost:8081/order/createOrder")
							.body("{\"userId\": \"1001\",\"commodityCode\": \"2001\",\"count\": 2,\"money\": 10}")
							.request();
				} catch (Exception e) {
					log.error("", e);
				} finally {
					countDownLatch.countDown();
				}
			});
		}
		
		for (int i = 0; i < 10; i++) {
			String response = HttpUtils.get("http://localhost:8081/order/findOrderByUserId/1").request();
			log.info("请求[findOrderByUserId]: {}", response);
		}
		
	}
	
	@Test
	public void testWarmUp() {
		ExecutorService executor = CopilotExecutors.of("order-pool")
				.corePoolSize(10)
				.maxPoolSize(18)
				.prestartAllCoreThreads()
				.build();
		
		CountDownLatch countDownLatch = new CountDownLatch(10);
		
		for (int i = 0; i < 10; i++) {
			executor.execute(() -> {
				try {
					Object response = HttpUtils.get("http://localhost:8081/order/findOrderByUserId/1").request();
					System.out.println(response);
				} finally {
					countDownLatch.countDown();
				}
			});
		}
		
		try {
			countDownLatch.await();
			System.out.println("开始休眠10秒");
			SECONDS.sleep(10);
			System.out.println("休眠结束, 应该一次可以通过10个请求");
			System.out.println("=====================================================");
			SECONDS.sleep(1);
		} catch (InterruptedException e) {
			throw new RuntimeException(e);
		}
		
		CountDownLatch countDownLatch1 = new CountDownLatch(10);
		
		for (int i = 0; i < 10; i++) {
			executor.execute(() -> {
				try {
					Object response = HttpUtils.get("http://localhost:8081/order/findOrderByUserId/1").request();
					System.out.println(response);
				} finally {
					countDownLatch1.countDown();
				}
			});
		}
		
		try {
		countDownLatch1.await();
		}catch (Exception e) {
			
		}
	}
	
	@Test
	public void testWarmUp2() {
		CountDownLatch countDownLatch = new CountDownLatch(10);
		for (int i = 0; i < 10; i++) {
			new Thread(new Runnable() {
				
				@Override
				public void run() {
					for (int j = 0; j < 100; j++) {
						String response = HttpUtils.get("http://localhost:8081/order/findOrderByUserId/1").request();
						log.info(response);
						try {
							SECONDS.sleep(1);
							countDownLatch.countDown();
						} catch (InterruptedException e) {
							e.printStackTrace();
						}
					}
				}
			}).start();
			
			try {
				countDownLatch.await();
			} catch (InterruptedException e) {
				throw new RuntimeException(e);
			}
		}
		
	}
	
	@Test
	public void testqueueWait() {
		for (int j = 0; j < 1; j++) {
			String response = HttpUtils.get("http://localhost:8087/trade/after-sale/page")
					.addParam("pageNo", 1)
					.addParam("&pageSize", 10)
					.addParam("createTime", "2023-08-17 22:31:26")
					.addParam("createTime", "2025-04-23 18:03:01")
					.request();
			log.info(DateUtils.format(new Date()));
			log.info("Success");
			
		}
	}
	
	@Test
	public void testDegrade() {
		ExecutorService executor = CopilotExecutors.of("DEGRADE")
				.corePoolSize(5)
				.prestartAllCoreThreads()
				.build();
		
		CountDownLatch countDownLatch = new CountDownLatch(100);
		
		for (int i = 0; i < 100; i++) {
			executor.execute(() -> {
				Object response = HttpUtils.get("http://localhost:8080/portal/test").request();
				System.out.println(response);
				countDownLatch.countDown();
			});
		}
		
		try {
			countDownLatch.await();
		} catch (InterruptedException e) {
			throw new RuntimeException(e);
		}
	}
	
	@Test
	public void testExceptionCounter() {
		CountDownLatch countDownLatch = new CountDownLatch(50);
		ExecutorService executor = CopilotExecutors.of("rico")
				.corePoolSize(10)
				.prestartAllCoreThreads()
				.build();
		for (int i = 0; i < 50; i++) {
			executor.execute(() -> {
				Object response = HttpUtils.get("http://localhost:8080/portal/test2").request();
				System.out.println(response);
				countDownLatch.countDown();
			});
		}
		
		try {
			countDownLatch.await();
		} catch (InterruptedException e) {
			throw new RuntimeException(e);
		}
	}
}
