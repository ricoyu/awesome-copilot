package com.awesomecopilot.algorithm;

public class PrintTwice {
	
	public static void main(String[] args) {
		//循环两边数组
		int[] arr = {1, 2, 3, 4, 5};
		int n = arr.length;
		for (int i = 0; i < 2 * n; i++) {
			int index = i % n;
			System.out.print(arr[index] + " ");
		}
	}
}
