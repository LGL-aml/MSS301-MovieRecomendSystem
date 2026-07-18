<#import "template.ftl" as layout>
<@layout.registrationLayout displayMessage=!messagesPerField.existsError('username','password') displayInfo=realm.password && realm.registrationAllowed && !registrationDisabled??; section>
    <#if section = "header">
    <#elseif section = "form">
        <#if realm.password>
            <form id="kc-form-login" class="lp-form" onsubmit="login.disabled = true; return true;" action="${url.loginAction}" method="post">
                <#if !usernameHidden??>
                    <div class="lp-field">
                        <label class="lp-label" for="username">
                            <#if !realm.loginWithEmailAllowed>
                                ${msg("username")}
                            <#elseif !realm.registrationEmailAsUsername>
                                ${msg("usernameOrEmail")}
                            <#else>
                                ${msg("email")}
                            </#if>
                        </label>
                        <input
                            tabindex="1"
                            id="username"
                            class="lp-input<#if messagesPerField.existsError('username','password')> lp-input-error</#if>"
                            name="username"
                            value="${(login.username!'')}"
                            type="text"
                            autofocus
                            autocomplete="username"
                            aria-invalid="<#if messagesPerField.existsError('username','password')>true</#if>"
                            placeholder="your@email.com"
                        />
                    </div>
                </#if>

                <div class="lp-field">
                    <label class="lp-label" for="password">${msg("password")}</label>
                    <div class="lp-input-wrap">
                        <input
                            tabindex="2"
                            id="password"
                            class="lp-input<#if messagesPerField.existsError('username','password')> lp-input-error</#if>"
                            name="password"
                            type="password"
                            autocomplete="current-password"
                            aria-invalid="<#if messagesPerField.existsError('username','password')>true</#if>"
                            placeholder="••••••••"
                        />
                        <button
                            class="lp-eye"
                            type="button"
                            aria-label="${msg('showPassword')}"
                            aria-controls="password"
                            data-password-toggle
                            data-label-show="${msg('showPassword')}"
                            data-label-hide="${msg('hidePassword')}"
                        >
                            <svg class="lp-eye-icon" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
                              <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"></path>
                              <circle cx="12" cy="12" r="3"></circle>
                            </svg>
                        </button>
                    </div>
                </div>

                <#if messagesPerField.existsError('username','password')>
                    <p class="lp-error" aria-live="polite">
                        ${kcSanitize(messagesPerField.getFirstError('username','password'))?no_esc}
                    </p>
                </#if>

                <div class="lp-row">
                    <#if realm.rememberMe && !usernameHidden??>
                        <label class="lp-check">
                            <#if login.rememberMe??>
                                <input tabindex="3" id="rememberMe" name="rememberMe" type="checkbox" checked>
                            <#else>
                                <input tabindex="3" id="rememberMe" name="rememberMe" type="checkbox">
                            </#if>
                            <span>${msg("rememberMe")}</span>
                        </label>
                    <#else>
                        <span></span>
                    </#if>
                    <#if realm.resetPasswordAllowed>
                        <a tabindex="5" class="lp-link" href="${url.loginResetCredentialsUrl}">${msg("doForgotPassword")}</a>
                    </#if>
                </div>

                <input type="hidden" id="id-hidden-input" name="credentialId" <#if auth.selectedCredential?has_content>value="${auth.selectedCredential}"</#if>/>
                <button tabindex="4" class="lp-btn" name="login" id="kc-login" type="submit">${msg("doLogIn")}</button>
            </form>
        </#if>
        <script type="module">
          const btn = document.querySelector('[data-password-toggle]');
          const input = document.getElementById('password');
          if (btn && input) {
            btn.addEventListener('click', () => {
              const show = input.type === 'password';
              input.type = show ? 'text' : 'password';
              btn.setAttribute('aria-label', show ? btn.dataset.labelHide : btn.dataset.labelShow);
            });
          }
        </script>
        <p class="lp-footer-note">
            ${msg("noAccount")}
            <a class="lp-link" href="http://localhost:3000/auth/signup">${msg("doRegister")}</a>
        </p>
    <#elseif section = "info">
    </#if>
</@layout.registrationLayout>
