import ballerina/oauth2;
import ballerina/http;

configurable string authCodeEPUrl = "https://api.example.com/v2/profiles";
configurable string authCodeEPTokenUrl = "https://idp.example.com/oauth2/token";
configurable string authCodeEPRefreshToken = "ac-refresh-token";
configurable string authCodeEPClientId = "ac-client";
configurable string authCodeEPClientSecret = "ac-secret";

final http:Client authCodeEPClient = check new (authCodeEPUrl, {auth: {refreshUrl: authCodeEPTokenUrl, refreshToken: authCodeEPRefreshToken, clientId: authCodeEPClientId, clientSecret: authCodeEPClientSecret}});

configurable string clientCredsEPUrl = "https://api.example.com/v2/customers";
configurable string clientCredsEPTokenUrl = "https://idp.example.com/oauth2/token";
configurable string clientCredsEPClientId = "cc-client";
configurable string clientCredsEPClientSecret = "cc-secret";

final http:Client clientCredsEPClient = check new (clientCredsEPUrl, {auth: {tokenUrl: clientCredsEPTokenUrl, clientId: clientCredsEPClientId, clientSecret: clientCredsEPClientSecret, optionalParams: {"scope": "read write", "audience": "customers"}, credentialBearer: oauth2:POST_BODY_BEARER}});

configurable string passwordEPUrl = "https://api.example.com/v2/accounts";
configurable string passwordEPTokenUrl = "https://idp.example.com/oauth2/token";
configurable string passwordEPUsername = "alice";
configurable string passwordEPPassword = "alice-pass";
configurable string passwordEPClientId = "pw-client";
configurable string passwordEPClientSecret = "pw-secret";

final http:Client passwordEPClient = check new (passwordEPUrl, {auth: {tokenUrl: passwordEPTokenUrl, username: passwordEPUsername, password: passwordEPPassword, clientId: passwordEPClientId, clientSecret: passwordEPClientSecret}});
