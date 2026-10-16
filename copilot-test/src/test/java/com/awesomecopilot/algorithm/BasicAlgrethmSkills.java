package com.awesomecopilot.algorithm;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.stream.Collectors;

public class BasicAlgrethmSkills {
	
	@Test
	public void testint_arr_to_arraylist() {
		int[] arr = {1, 2, 3, 4, 5};
		ArrayList<Integer> list = Arrays.stream(arr).boxed().collect(Collectors.toCollection(ArrayList::new));
		System.out.println(list);
		
		//List 转 String
		String str = list.stream().map(String::valueOf).collect(Collectors.joining(","));
		System.out.println(str);
	}
	
	@Test
	public void testString_of_nums_to_int_arr() {
		String nums = "1,2,3,4,5";
		int[] array = Arrays.stream(nums.split(",")).mapToInt(Integer::parseInt).toArray();
		System.out.println(Arrays.toString(array));
	}
}
