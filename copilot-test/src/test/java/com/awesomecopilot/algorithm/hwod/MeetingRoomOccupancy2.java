package com.awesomecopilot.algorithm.hwod;

import com.awesomecopilot.common.lang.utils.ArrayUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Scanner;

/**
 * 会议室占用时间段
 * <p>
 * 一、题目描述 <p>
 * 现有若干个会议，所有会议共享一个会议室，用数组表示各个会议的开始时间和结束时间，
 * <p>
 * 格式为: [[会议1开始时间，会议1结束时间]，[会议2开始时间，会议2结束时间]] 请计算会议室占用时间段。
 * <p>
 * 二、输入描述
 * <p>
 * [[会议1开始时间，会议1结束时间]，[会议2开始时间，会议2结束时间] ]
 * <p>
 * 备注:
 * <p>
 * 会议个数范围: [1,100]
 * <p>
 * 会议室时间段: [1,24]
 * <p>
 * 三、输出描述
 * <p>
 * 输出格式与输入一致,具体请看用例。
 * <p>
 * [[会议开始时间，会议结束时间]，[会议开始时间，会议结束时间]
 * <pre>
 * 1、输入
 * [[1 ,4],[4,5]]
 *
 * 2、输出
 * [[1,5]]
 * </pre>
 * <p/>
 * Copyright: Copyright (c) 2025-06-13 9:24
 * <p/>
 * Company: Sexy Uncle Inc.
 * <p/>
 *
 * @author Rico Yu  ricoyu520@gmail.com
 * @version 1.0
 */
public class MeetingRoomOccupancy2 {
	
	public static void main(String[] args) {
		Scanner scanner = new Scanner(System.in);
		System.out.print("请输入会议开始结束时间段: ");
		String input = scanner.nextLine().trim();
		int[][] meetings = ArrayUtils.parseTwoDimensionArray(input);
		List<int[]> result = mergeMeetings(meetings);
		for (int[] ints : result) {
			System.out.println(Arrays.toString(ints));
		}
	}
	
	/**
	 * 合并会议时间段
	 *
	 * @param meetings 输入的会议时间段
	 * @return 合并后的会议时间段
	 */
	public static List<int[]> mergeMeetings(int[][] meetings) {
		List<int[]> results = new ArrayList<>();
		Arrays.sort(meetings, Comparator.comparingInt(a -> a[0]));
		int begin = meetings[0][0];
		int end = meetings[0][1];
		
		for (int i = 1; i < meetings.length; i++) {
			int[] meeting = meetings[i];
			if (meeting[0] <= end) { //说明会议有重叠
				end = Math.max(meeting[1], end);
			} else if (meeting[0] < end) {
				results.add(new int[]{begin, end});
				begin = meeting[0];
				end = meeting[1];
			}
		}
		results.add(new int[]{begin, end});
		return results;
	}
}
