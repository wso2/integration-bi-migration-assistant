import ballerina/http;
import ballerina/test;

@test:Config {}
function getOrderSuccessTest() returns error? {
    Context ctx = {attributes: {}};
    // Execution (Act)
    // http client request
    http:Client munit\-http\-request\-configuration = check new ("localhost:8081");
    http:Response clientResult0 = check munit\-http\-request\-configuration->/orders/'1.get(headers = {"X-Correlation-ID": ctx.correlationId});
    ctx.payload = check clientResult0.getJsonPayload();
    // Validation (Assert)
    test:assertEquals(clientResult0.statusCode, 200);
}

@test:Config {}
function requestInTryTest() returns error? {
    Context ctx = {attributes: {}};
    // Execution (Act)
    // http client request
    http:Client munit\-http\-request\-configuration = check new ("localhost:8081");
    http:Response clientResult1 = check munit\-http\-request\-configuration->/orders/'2.get(headers = {"X-Correlation-ID": ctx.correlationId});
    ctx.payload = check clientResult1.getJsonPayload();
    // Validation (Assert)
    test:assertEquals(ctx.attributes.statusCode, 200);
}

@test:Config {}
function requestThenFlowRefTest() returns error? {
    Context ctx = {attributes: {}};
    // Execution (Act)
    // http client request
    http:Client munit\-http\-request\-configuration = check new ("localhost:8081");
    http:Response clientResult2 = check munit\-http\-request\-configuration->/orders/'3.get(headers = {"X-Correlation-ID": ctx.correlationId});
    ctx.payload = check clientResult2.getJsonPayload();
    // TODO: failed to find flow callBackend
    callBackend(ctx);
    // Validation (Assert)
    test:assertEquals(ctx.attributes.statusCode, 404);
}

@test:Config {}
function quotedMatcherTest() returns error? {
    Context ctx = {attributes: {}};
    // Execution (Act)
    ctx.payload = "ab";
    // Validation (Assert)
    test:assertEquals(ctx.payload, "a" + "b");
    test:assertEquals(ctx.payload, "");
    test:assertEquals(ctx.payload.code + "x", {code: ctx.payload.code});
}

@test:Config {}
function ctxOnlyInMessageTest() returns error? {
    // Validation (Assert)
    test:assertFail("ctx not initialised");
}
