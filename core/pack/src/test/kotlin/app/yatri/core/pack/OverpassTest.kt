package app.yatri.core.pack

import app.yatri.core.pack.osm.Overpass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverpassTest {
    @Test fun parsesNodesAndWays() {
        val body = """{"elements":[
          {"type":"node","lat":13.05,"lon":80.27,"tags":{"amenity":"restaurant","name":"Saravana Bhavan","cuisine":"indian;south_indian","diet:vegetarian":"only"}},
          {"type":"way","center":{"lat":13.06,"lon":80.28},"tags":{"amenity":"cafe","name":"Cafe X"}},
          {"type":"node","lat":1,"lon":1,"tags":{"amenity":"cafe"}}]}"""
        val out = Overpass.parseEat(body)
        assertEquals(2, out.size)
        assertTrue(out[0].vegOnly)
        assertEquals(listOf("indian", "south_indian"), out[0].cuisine)
        assertEquals(13.06, out[1].lat, 1e-9)
    }
}

class ViewpointTest {
    @org.junit.Test fun parsesViewpointsWithAndWithoutNames() {
        val v = app.yatri.core.pack.osm.Overpass.parseViewpoints(
            """{"elements":[{"type":"node","lat":10.1,"lon":77.4,"tags":{"tourism":"viewpoint","name":"Pillar Rocks"}},
               {"type":"node","lat":10.2,"lon":77.5,"tags":{"tourism":"viewpoint"}},{"type":"way","center":{"lat":10.3,"lon":77.6}}]}""",
        )
        org.junit.Assert.assertEquals(3, v.size)
        org.junit.Assert.assertEquals("Pillar Rocks", v[0].name)
        org.junit.Assert.assertNull(v[1].name)
    }
}
