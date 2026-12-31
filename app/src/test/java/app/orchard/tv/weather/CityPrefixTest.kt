package app.orchard.tv.weather

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CityPrefixTest {
    @Test fun retainDistrictPrefixAndKeepMunicipalityAndRegionLookup() {
        val context = RuntimeEnvironment.getApplication()
        for ((q, province, district) in listOf(
            Triple("山东省市北区", "山东", "市北"), Triple("山东市北区", "山东", "市北"),
            Triple("山东省市中区", "山东", "市中"), Triple("四川省市中区", "四川", "市中"),
            Triple("北京市朝阳区", "北京", "朝阳"), Triple("河南省商丘市", "河南", "商丘"),
            Triple("广西壮族自治区南宁市", "广西", "南宁")
        )) {
            val city = Cities.find(context, q)
            assertEquals(q, province, city?.province)
            assertEquals(q, district, city?.name)
        }
    }
}
