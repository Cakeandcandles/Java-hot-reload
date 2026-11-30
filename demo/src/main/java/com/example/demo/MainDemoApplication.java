package com.example.demo;

public class MainDemoApplication {
    public static void main(String[] args) throws Exception {
        Greeter greeter = new Greeter();
        while (true) {
            System.out.println(greeter.greet());
            Thread.sleep(1000);
        }
    }
}
