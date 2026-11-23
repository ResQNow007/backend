package com.resqnow.auth.service.social;

import com.resqnow.auth.enums.AuthProvider;
import com.resqnow.auth.model.SocialUserInfo;

public interface SocialTokenVerifier {

    AuthProvider provider();

    SocialUserInfo verify(String token);
}
