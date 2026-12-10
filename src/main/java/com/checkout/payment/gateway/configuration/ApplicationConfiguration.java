package com.checkout.payment.gateway.configuration;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import java.time.Clock;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(
    title = "Payment Gateway API",
    version = "1.0",
    description = "Lets a merchant process a card payment through an acquiring bank and retrieve "
        + "previous payments. Requests and responses use snake_case JSON; amounts are integers "
        + "in minor units."))
public class ApplicationConfiguration {

  /** Injected wherever "now" matters (card expiry), so tests can use a fixed time. */
  @Bean
  public Clock clock() {
    return Clock.systemUTC();
  }

  /**
   * Strict JSON types: by default Jackson accepts "amount": "100" or "card_number": 2222... and
   * truncates "amount": 10.5 to 10. For payments a wrong type is rejected instead of guessed.
   * Jackson would also map a number to an enum by position ("currency": 0 would become GBP).
   */
  @Bean
  public Jackson2ObjectMapperBuilderCustomizer strictJsonTypes() {
    return builder -> builder
        .featuresToEnable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
        .postConfigurer(mapper -> {
          mapper.coercionConfigFor(LogicalType.Integer)
              .setCoercion(CoercionInputShape.String, CoercionAction.Fail)
              .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
              .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
          mapper.coercionConfigFor(LogicalType.Textual)
              .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
              .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
              .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
        });
  }
}
