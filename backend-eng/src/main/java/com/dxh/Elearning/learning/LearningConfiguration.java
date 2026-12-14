package com.dxh.Elearning.learning;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.time.Clock;

@Configuration
public class LearningConfiguration {
    @Bean public Clock reviewClock() { return Clock.systemUTC(); }
}
