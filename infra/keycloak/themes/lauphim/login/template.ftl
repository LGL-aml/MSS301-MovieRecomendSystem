<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false>
<!DOCTYPE html>
<html<#if realm.internationalizationEnabled> lang="${locale.currentLanguageTag}"</#if>>
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="robots" content="noindex, nofollow">
    <title>${msg("loginTitle",(realm.displayName!''))}</title>
    <link rel="preconnect" href="https://fonts.googleapis.com">
    <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
    <link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700;800&display=swap" rel="stylesheet">
    <#if properties.styles?has_content>
        <#list properties.styles?split(' ') as style>
            <link href="${url.resourcesPath}/${style}" rel="stylesheet" />
        </#list>
    </#if>
</head>
<body class="lp-body">
  <main class="lp-page">
    <div class="lp-wrap">
      <div class="lp-brand">
        <img class="lp-logo" src="${url.resourcesPath}/img/logo.png" alt="LauPhim" />
        <h1 class="lp-wordmark">LauPhim</h1>
        <p class="lp-subtitle">Đăng nhập để tiếp tục xem phim</p>
      </div>

      <section class="lp-panel">
        <#if displayMessage && message?has_content && (message.type != 'warning' || !isAppInitiatedAction??)>
          <div class="lp-alert lp-alert-${message.type}">
            ${kcSanitize(message.summary)?no_esc}
          </div>
        </#if>

        <#nested "form">

        <#if displayInfo>
          <div class="lp-footer-note">
            <#nested "info">
          </div>
        </#if>
      </section>
    </div>
  </main>
</body>
</html>
</#macro>
