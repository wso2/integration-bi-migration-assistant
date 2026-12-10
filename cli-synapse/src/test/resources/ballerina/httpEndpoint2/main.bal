import ballerina/http;

configurable string inventoryEpUrl = "http://localhost:9090/inventory";

final http:Client inventoryEpClient = check new (inventoryEpUrl, {timeout: 30});

configurable string orderEPUrl = "https://orders.example.com:8443/api/v1/orders";
configurable string orderEPUsername = "orderUser";
configurable string orderEPPassword = "orderPass";

final http:Client orderEPClient = check new (orderEPUrl, {timeout: 1.5, auth: {username: orderEPUsername, password: orderEPPassword}});
