package io.github.aborgatin.familyapp.links.shortcut;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.error.ApiError;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * Every error under {@link ShortcutSecurityConfig#PATH} as {@code {code, params, message}}: the
 * app's one error mapping ({@code error.internal.ApiExceptionHandler}) answers {@code {code,
 * params}}, and this adds the text the Shortcut shows ({@link ShortcutMessages}), whichever handler
 * failed, or none. {@link #write} is the same for a refusal that never reaches MVC.
 */
@ConditionalOnWebApplication
@ControllerAdvice
class ShortcutErrors implements ResponseBodyAdvice<Object> {

  private final ObjectMapper json;

  ShortcutErrors(ObjectMapper json) {
    this.json = json;
  }

  record Body(String code, Map<String, Object> params, String message) {

    static Body of(ApiError error) {
      return new Body(error.code(), error.params(), ShortcutMessages.of(error));
    }
  }

  void write(HttpServletResponse response, HttpStatus status, String code) throws IOException {
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    json.writeValue(response.getOutputStream(), Body.of(ApiError.of(code)));
  }

  @Override
  public boolean supports(
      MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
    return true;
  }

  @Override
  @Nullable
  public Object beforeBodyWrite(
      @Nullable Object body,
      MethodParameter returnType,
      MediaType contentType,
      Class<? extends HttpMessageConverter<?>> converterType,
      ServerHttpRequest request,
      ServerHttpResponse response) {
    return body instanceof ApiError error
            && request.getURI().getPath().startsWith(ShortcutSecurityConfig.PATH)
        ? Body.of(error)
        : body;
  }
}
