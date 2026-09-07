package ddd.wave;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class WaveApplication { 

	public static void main(String[] args) {
		SpringApplication.run(WaveApplication.class, args);  
	}
}