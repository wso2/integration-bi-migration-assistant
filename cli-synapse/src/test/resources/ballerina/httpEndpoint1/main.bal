import ballerina/http;

configurable string stockQuoteEPUrl = "http://localhost:9000/services/SimpleStockQuoteService";

final http:Client stockQuoteEPClient = check new (stockQuoteEPUrl);
