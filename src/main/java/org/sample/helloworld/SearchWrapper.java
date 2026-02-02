package org.sample.helloworld;

import org.opensearch.core.action.ActionListener;
import org.opensearch.action.search.SearchRequest;
import org.opensearch.action.search.SearchResponse;
import org.opensearch.search.builder.SearchSourceBuilder;
import org.opensearch.index.query.QueryBuilders;
import org.opensearch.client.node.NodeClient;
// org/opensearch/core/action/ActionListener

public class SearchWrapper {

    private final NodeClient client;

    public SearchWrapper(NodeClient client) {
        this.client = client;
    }

    /**
     * 【关键改进】异步方法
     * 这个方法是非阻塞的，它会立即返回。
     */
    public void searchAsync(String indexName, String fieldName, String value, ResultCallback callback) {
        try {
            SearchRequest searchRequest = new SearchRequest(indexName);
            SearchSourceBuilder sourceBuilder = new SearchSourceBuilder();
            sourceBuilder.query(QueryBuilders.termQuery(fieldName, value));
            searchRequest.source(sourceBuilder);

            // 调用 NodeClient 的异步接口
            client.search(searchRequest, new ActionListener<SearchResponse>() {
                @Override
                public void onResponse(SearchResponse response) {
                    // 成功时，将结果转给我们的自定义回调
                    callback.onSuccess(response.toString());
                }

                @Override
                public void onFailure(Exception e) {
                    // 失败时，将异常转给我们的自定义回调
                    callback.onError(e);
                }
            });

        } catch (Exception e) {
            // 构建请求出错（例如参数非法），立即回调失败
            callback.onError(e);
        }
    }
}