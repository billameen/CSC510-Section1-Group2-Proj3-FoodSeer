package FoodSeer.ops;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Registers {@link OpsProperties}. */
@Configuration
@EnableConfigurationProperties ( OpsProperties.class )
public class OpsConfig {
}
