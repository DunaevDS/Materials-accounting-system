package ru.example.materials;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
// Включаем планировщик: он запускает фоновую публикацию событий outbox через OutboxPublisher.
@EnableScheduling
public class MaterialsAccountingApplication {
    public static void main(String[] args) {
        SpringApplication.run(MaterialsAccountingApplication.class, args);
    }
}
