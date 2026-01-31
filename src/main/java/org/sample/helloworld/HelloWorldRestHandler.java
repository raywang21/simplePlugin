package org.sample.helloworld;

import org.opensearch.client.node.NodeClient;
import org.opensearch.rest.BaseRestHandler;
import org.opensearch.rest.BytesRestResponse;
import org.opensearch.rest.RestRequest;
import org.opensearch.core.rest.RestStatus;

import java.util.List;
import java.nio.charset.StandardCharsets;

import static org.opensearch.rest.RestRequest.Method.GET;

public class HelloWorldRestHandler extends BaseRestHandler {

    @Override
    public String getName() {
        return "helloworld_rest_handler";
    }

    @Override
    public List<Route> routes() {
        return List.of(new Route(GET, "/_plugins/helloworld"));
    }

    @Override
    protected RestChannelConsumer prepareRequest(RestRequest request, NodeClient client) {
        return channel -> {
            String responseStr = "{\"message\":\"hello\"}";
            BytesRestResponse response = new BytesRestResponse(RestStatus.OK, "application/json", responseStr);
            channel.sendResponse(response);
        };
    }
}
