package example.businessapp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 業務アプリの作例のサーバ。 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class BusinessApplication {

  public static void main(String[] arguments) {
    SpringApplication.run(BusinessApplication.class, arguments);
  }
}
