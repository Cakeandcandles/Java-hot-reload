package com.example.demo;

public class MainDemoApplication {
    public static void main(String[] args) throws Exception {
        while (true) {
            System.out.println(Greeter.greet());
            Thread.sleep(1000);
        }
    }
}
