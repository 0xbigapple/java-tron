package org.tron.core.jsonrpc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.tron.core.jsonrpc.JsonRpcTestSupport.handleJsonRpc;
import static org.tron.core.jsonrpc.JsonRpcTestSupport.jsonParams;
import static org.tron.core.jsonrpc.JsonRpcTestSupport.newJsonRpcServer;

import com.google.protobuf.ByteString;
import com.googlecode.jsonrpc4j.JsonRpcServer;
import java.util.Collections;
import org.junit.Test;
import org.tron.common.BaseMethodTest;
import org.tron.common.args.Witness;
import org.tron.common.crypto.ECKey;
import org.tron.common.parameter.CommonParameter;
import org.tron.common.runtime.TvmTestUtils;
import org.tron.common.utils.ByteArray;
import org.tron.common.utils.Commons;
import org.tron.consensus.Consensus;
import org.tron.consensus.base.Param;
import org.tron.core.capsule.BlockCapsule;
import org.tron.core.capsule.TransactionCapsule;
import org.tron.core.services.jsonrpc.TronJsonRpcImpl;
import org.tron.json.JSONObject;

public class ContractDeploymentValueTest extends BaseMethodTest {

  private final ECKey owner = new ECKey();

  @Override
  protected void beforeContext() {
    CommonParameter args = CommonParameter.getInstance();
    Witness witness = args.getGenesisBlock().getWitnesses().get(0);
    witness.setAddress(owner.getAddress());
    args.getGenesisBlock().setWitnesses(Collections.singletonList(witness));
  }

  @Test
  public void deploymentValueAfterInclusion() throws Exception {
    // Give this DPoS instance its own parameters so other tests can reuse the same JVM.
    Param params = mock(Param.class);
    when(params.getGenesisBlock()).thenReturn(CommonParameter.getInstance().getGenesisBlock());
    context.getBean(Consensus.class).start(params);
    dbManager.getDynamicPropertiesStore().saveAllowCreationOfContracts(1);
    // Allow for pauses on shared CI workers during contract creation.
    dbManager.getDynamicPropertiesStore().saveMaxCpuTimeOfOneTx(5_000L);
    Commons.adjustBalance(dbManager.getAccountStore(), owner.getAddress(), 1_000_000_000L,
        dbManager.getDynamicPropertiesStore().disableJavaLangMath());

    // The payable init code returns a single STOP byte as the runtime code.
    TransactionCapsule tx = new TransactionCapsule(TvmTestUtils
        .generateDeploySmartContractAndGetTransaction("Payable", owner.getAddress(), "[]",
            "60016000f3", 1_000_000L, 100_000_000L, 100, null, 1));
    chainBaseManager.setBlockReference(tx);
    tx.setExpiration(chainBaseManager.getHeadBlockTimeStamp() + 60_000L);
    tx.sign(owner.getPrivKeyBytes());
    assertTrue(dbManager.pushTransaction(tx));

    ByteString address = ByteString.copyFrom(owner.getAddress());
    Param.Miner miner = params.new Miner(owner.getPrivKeyBytes(), address, address);
    BlockCapsule block = dbManager.generateBlock(miner, chainBaseManager.getNextBlockSlotTime(),
        Long.MAX_VALUE);
    assertEquals(1, block.getTransactions().size());
    dbManager.pushBlock(block);

    String hash = ByteArray.toJsonHex(tx.getTransactionId().getBytes());
    String blockHash = ByteArray.toJsonHex(block.getBlockId().getBytes());
    String height = ByteArray.toJsonHex(block.getNum());
    JsonRpcServer rpc = newJsonRpcServer(context.getBean(TronJsonRpcImpl.class));
    JSONObject receipt = query(rpc, "eth_getTransactionReceipt", hash).getJSONObject("result");
    assertEquals("0x1", receipt.getString("status"));
    assertEquals(blockHash, receipt.getString("blockHash"));
    assertEquals(height, receipt.getString("blockNumber"));
    assertEquals("0xf4240", query(rpc, "eth_getBalance", receipt.getString("contractAddress"),
        "latest").getString("result"));

    String index = receipt.getString("transactionIndex");
    assertDeployment(query(rpc, "eth_getTransactionByHash", hash).getJSONObject("result"), hash);
    assertDeployment(query(rpc, "eth_getTransactionByBlockHashAndIndex", blockHash, index)
        .getJSONObject("result"), hash);
    assertDeployment(query(rpc, "eth_getTransactionByBlockNumberAndIndex", height, index)
        .getJSONObject("result"), hash);
    assertDeployment(query(rpc, "eth_getBlockByHash", blockHash, true).getJSONObject("result")
        .getJSONArray("transactions").getJSONObject(0), hash);
    assertDeployment(query(rpc, "eth_getBlockByNumber", height, true).getJSONObject("result")
        .getJSONArray("transactions").getJSONObject(0), hash);
  }

  private static JSONObject query(JsonRpcServer rpc, String method, Object... params)
      throws Exception {
    JSONObject response = handleJsonRpc(rpc, method, jsonParams(params));
    assertFalse(method + " failed: " + response, response.containsKey("error"));
    return response;
  }

  private static void assertDeployment(JSONObject transaction, String hash) {
    assertEquals(hash, transaction.getString("hash"));
    assertEquals("0xf4240", transaction.getString("value"));
  }
}
