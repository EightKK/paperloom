package example.businessapp.web;

import example.businessapp.AppProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 帳票の置き場（samples）を /forms/ で配信する。画面（ブラウザ）は、サーバが PDF に使うのと同じファイルを読む。
 * 帳票定義は置き換えるとすぐに使われるよう、キャッシュさせない（変わっていなければ 304 を返す）。
 * API（/api/**）には、ほかのサイトのページから送られた、状態を変える要求を断る守り（CrossSiteRequestGuard）を付ける。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

  private final AppProperties properties;

  public WebConfig(AppProperties properties) {
    this.properties = properties;
  }

  @Override
  public void addResourceHandlers(ResourceHandlerRegistry registry) {
    registry
        .addResourceHandler("/forms/**")
        .addResourceLocations(properties.formsDir().toUri().toString())
        .setCacheControl(CacheControl.noCache());
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(new CrossSiteRequestGuard()).addPathPatterns("/api/**");
  }
}
