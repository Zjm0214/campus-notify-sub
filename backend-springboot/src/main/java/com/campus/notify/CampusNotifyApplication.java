package com.campus.notify;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 校园信息智能订阅系统 - 后端入口
 */
@EnableAsync
@EnableScheduling
@SpringBootApplication
public class CampusNotifyApplication {

    public static void main(String[] args) {
        SpringApplication.run(CampusNotifyApplication.class, args);
    }
}
