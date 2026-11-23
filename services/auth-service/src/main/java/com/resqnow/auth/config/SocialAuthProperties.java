package com.resqnow.auth.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "security.social")
public class SocialAuthProperties {

    private Google google = new Google();

    private Facebook facebook = new Facebook();

    @Getter
    @Setter
    public static class Google {
        private String clientId;
    }

    @Getter
    @Setter
    public static class Facebook {
        private String appId;
        private String appSecret;
        private String graphApiVersion = "v27.0";
    }
}
