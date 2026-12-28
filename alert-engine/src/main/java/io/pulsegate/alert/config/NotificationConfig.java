package io.pulsegate.alert.config;

import java.util.concurrent.ThreadPoolExecutor;

import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;

@Configuration
@EnableAsync
public class NotificationConfig {

    /**
     * Email goes out on its own threads so a slow SMTP server holds up
     * notifications, never rule evaluation. When the queue is full the
     * submitting consumer thread sends the mail itself: back-pressure on
     * evaluation is preferable to dropping alerts.
     */
    @Bean
    ThreadPoolTaskExecutor notificationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("notify-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(20);
        return executor;
    }

    @Bean
    @LoadBalanced
    RestClient.Builder loadBalancedRestClientBuilder(NotificationProperties properties) {
        ClientHttpRequestFactorySettings settings = ClientHttpRequestFactorySettings.defaults()
                .withConnectTimeout(properties.directoryTimeout())
                .withReadTimeout(properties.directoryTimeout());
        return RestClient.builder().requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings));
    }
}
