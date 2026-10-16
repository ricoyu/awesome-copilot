package com.awesomecopilot.algorithm;

public class Ensure_k_less_than_arr_length {
	
	public static void main(String[] args) {
		int[] arr = {1, 2, 3, 4, 5};
		int len = arr.length;
		int n = 100;
		for (int i = 0; i < n; i++) {
			int k = i % len;
			System.out.print(k + " ");
			
		}
	}
}
