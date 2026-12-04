package com.cashbackdetective;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class CashbackApplication {
    public static void main(String[] args) {
        SpringApplication.run(CashbackApplication.class, args);
    }
}

@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
class WorkerScheduling {
    @org.springframework.context.annotation.Bean
    @org.springframework.context.annotation.Primary
    org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler taskScheduler() {
        return scheduler("reconciliation-");
    }

    @org.springframework.context.annotation.Bean
    org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler statementScheduler() {
        return scheduler("statement-import-");
    }

    private static org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler scheduler(String prefix) {
        var scheduler = new org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix(prefix);
        return scheduler;
    }
}
