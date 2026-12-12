package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.CryptoProto
import com.example.core.NetworkOptimizer
import com.example.core.UpdateManager
import com.example.engine.AccountGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("RC Glory Pro", appName)
  }

  @Test
  fun `account generator builds distinct valid major and login data payloads`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val gen = AccountGenerator(NetworkOptimizer(context))

    val (bdMlp, bdLdp) = gen.genGetPayload(
      accessToken = "tok_test_123",
      openId = "oid_test_123",
      platform = "4",
      version = "1.132.1",
      langCode = "rc_bd",
      region = "BD"
    )
    assertTrue(bdMlp.isNotEmpty() && bdMlp.size % 16 == 0)
    assertTrue(bdLdp.isNotEmpty() && bdLdp.size % 16 == 0)
    assertFalse(bdMlp.contentEquals(bdLdp))

    val bdMajorDec = CryptoProto.decodeRawFieldsMulti(CryptoProto.aesDecryptOrNull(bdMlp)!!)
    assertEquals("4", CryptoProto.getFirstString(bdMajorDec, 99))
    assertEquals("BD", CryptoProto.getFirstString(bdMajorDec, 26))

    val bdLoginDec = CryptoProto.decodeRawFieldsMulti(CryptoProto.aesDecryptOrNull(bdLdp)!!)
    assertEquals("0", CryptoProto.getFirstString(bdLoginDec, 99))
    assertEquals("Dhaka", CryptoProto.getFirstString(bdLoginDec, 90))

    val (_, indLdp) = gen.genGetPayload(
      accessToken = "tok_test_456",
      openId = "oid_test_456",
      platform = "4",
      version = "1.132.1",
      langCode = "rc_ind",
      region = "IND"
    )
    val indLoginDec = CryptoProto.decodeRawFieldsMulti(CryptoProto.aesDecryptOrNull(indLdp)!!)
    assertEquals("Jabalpur", CryptoProto.getFirstString(indLoginDec, 90))
    assertEquals("MP", CryptoProto.getFirstString(indLoginDec, 91))
  }

  @Test
  fun `update manager persists unique device id`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val net = NetworkOptimizer(context)
    val mgr1 = UpdateManager(context, net)
    val id1 = mgr1.usageState.value.deviceId
    assertTrue(id1.startsWith("RC-"))
    assertNotNull(mgr1.usageState.value.todayDate)

    val mgr2 = UpdateManager(context, net)
    assertEquals(id1, mgr2.usageState.value.deviceId)
  }
}
