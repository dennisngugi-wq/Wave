package ddd.wave;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableAsync
@EnableScheduling
// Sessions and Redis repositories are switched on by cluster/RedisConfig only when wave.redis.enabled=true.
@SpringBootApplication(exclude = { org.springframework.boot.autoconfigure.session.SessionAutoConfiguration.class,
		org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration.class })
public class WaveApplication { 

	public static void main(String[] args) {
		SpringApplication.run(WaveApplication.class, args);  
	}
}