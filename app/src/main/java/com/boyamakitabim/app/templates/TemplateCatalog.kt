package com.boyamakitabim.app.templates

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import com.boyamakitabim.app.R
import com.boyamakitabim.app.conversion.ColoringPageProcessor
import com.boyamakitabim.app.painting.paintingDirectory
import com.boyamakitabim.app.painting.writePng
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class TemplateCategory(@param:StringRes val title: Int) {
    ANIMALS(R.string.category_animals), NATURE(R.string.category_nature), DINOSAURS(R.string.category_dinosaurs),
    SPACE(R.string.category_space), VEHICLES(R.string.category_vehicles);

    val pages get() = ColoringTemplate.entries.filter { it.category == this }
}

internal enum class ColoringTemplate(
    val category: TemplateCategory, @param:StringRes val title: Int,
    @param:DrawableRes val drawing: Int, val detailed: Boolean = false,
) {
    FISH(TemplateCategory.ANIMALS, R.string.template_fish, R.drawable.template_fish),
    TURTLE(TemplateCategory.ANIMALS, R.string.template_turtle, R.drawable.template_turtle, true),
    RABBIT(TemplateCategory.ANIMALS, R.string.template_rabbit, R.drawable.template_rabbit),
    BUTTERFLY(TemplateCategory.ANIMALS, R.string.template_butterfly, R.drawable.template_butterfly, true),
    TREE(TemplateCategory.NATURE, R.string.template_tree, R.drawable.template_tree),
    FLOWER(TemplateCategory.NATURE, R.string.template_flower, R.drawable.template_flower, true),
    RAINCLOUD(TemplateCategory.NATURE, R.string.template_raincloud, R.drawable.template_raincloud),
    VALLEY(TemplateCategory.NATURE, R.string.template_valley, R.drawable.template_valley, true),
    LONG_NECK(TemplateCategory.DINOSAURS, R.string.template_longneck, R.drawable.template_longneck),
    THREE_HORNS(TemplateCategory.DINOSAURS, R.string.template_horns, R.drawable.template_horns, true),
    HATCHLING(TemplateCategory.DINOSAURS, R.string.template_hatchling, R.drawable.template_hatchling),
    STEGOSAURUS(TemplateCategory.DINOSAURS, R.string.template_stego, R.drawable.template_stego, true),
    RINGED_PLANET(TemplateCategory.SPACE, R.string.template_ringed_planet, R.drawable.template_ringed_planet),
    ASTRONAUT(TemplateCategory.SPACE, R.string.template_astronaut, R.drawable.template_astronaut, true),
    ROCKET(TemplateCategory.SPACE, R.string.template_rocket, R.drawable.template_rocket),
    LUNAR_ROVER(TemplateCategory.SPACE, R.string.template_rover, R.drawable.template_rover, true),
    SAILBOAT(TemplateCategory.VEHICLES, R.string.template_sailboat, R.drawable.template_sailboat),
    STEAM_TRAIN(TemplateCategory.VEHICLES, R.string.template_train, R.drawable.template_train, true),
    BALLOON(TemplateCategory.VEHICLES, R.string.template_balloon, R.drawable.template_balloon),
    TRACTOR(TemplateCategory.VEHICLES, R.string.template_tractor, R.drawable.template_tractor, true),
    CAT(TemplateCategory.ANIMALS, R.string.template_cat, R.drawable.template_cat),
    CAT_SCENE(TemplateCategory.ANIMALS, R.string.template_cat_scene, R.drawable.template_cat_scene, true),
    DOG(TemplateCategory.ANIMALS, R.string.template_dog, R.drawable.template_dog),
    DOG_SCENE(TemplateCategory.ANIMALS, R.string.template_dog_scene, R.drawable.template_dog_scene, true),
    FOX(TemplateCategory.ANIMALS, R.string.template_fox, R.drawable.template_fox),
    FOX_SCENE(TemplateCategory.ANIMALS, R.string.template_fox_scene, R.drawable.template_fox_scene, true),
    OWL(TemplateCategory.ANIMALS, R.string.template_owl, R.drawable.template_owl),
    OWL_SCENE(TemplateCategory.ANIMALS, R.string.template_owl_scene, R.drawable.template_owl_scene, true),
    PENGUIN(TemplateCategory.ANIMALS, R.string.template_penguin, R.drawable.template_penguin),
    PENGUIN_SCENE(TemplateCategory.ANIMALS, R.string.template_penguin_scene, R.drawable.template_penguin_scene, true),
    ELEPHANT(TemplateCategory.ANIMALS, R.string.template_elephant, R.drawable.template_elephant),
    ELEPHANT_SCENE(TemplateCategory.ANIMALS, R.string.template_elephant_scene, R.drawable.template_elephant_scene, true),
    WHALE(TemplateCategory.ANIMALS, R.string.template_whale, R.drawable.template_whale),
    WHALE_SCENE(TemplateCategory.ANIMALS, R.string.template_whale_scene, R.drawable.template_whale_scene, true),
    SNAIL(TemplateCategory.ANIMALS, R.string.template_snail, R.drawable.template_snail),
    SNAIL_SCENE(TemplateCategory.ANIMALS, R.string.template_snail_scene, R.drawable.template_snail_scene, true),
    FROG(TemplateCategory.ANIMALS, R.string.template_frog, R.drawable.template_frog),
    FROG_SCENE(TemplateCategory.ANIMALS, R.string.template_frog_scene, R.drawable.template_frog_scene, true),
    SHEEP(TemplateCategory.ANIMALS, R.string.template_sheep, R.drawable.template_sheep),
    SHEEP_SCENE(TemplateCategory.ANIMALS, R.string.template_sheep_scene, R.drawable.template_sheep_scene, true),
    HEDGEHOG(TemplateCategory.ANIMALS, R.string.template_hedgehog, R.drawable.template_hedgehog),
    HEDGEHOG_SCENE(TemplateCategory.ANIMALS, R.string.template_hedgehog_scene, R.drawable.template_hedgehog_scene, true),
    LION(TemplateCategory.ANIMALS, R.string.template_lion, R.drawable.template_lion),
    LION_SCENE(TemplateCategory.ANIMALS, R.string.template_lion_scene, R.drawable.template_lion_scene, true),
    GIRAFFE(TemplateCategory.ANIMALS, R.string.template_giraffe, R.drawable.template_giraffe),
    GIRAFFE_SCENE(TemplateCategory.ANIMALS, R.string.template_giraffe_scene, R.drawable.template_giraffe_scene, true),
    PANDA(TemplateCategory.ANIMALS, R.string.template_panda, R.drawable.template_panda),
    PANDA_SCENE(TemplateCategory.ANIMALS, R.string.template_panda_scene, R.drawable.template_panda_scene, true),
    OCTOPUS(TemplateCategory.ANIMALS, R.string.template_octopus, R.drawable.template_octopus),
    OCTOPUS_SCENE(TemplateCategory.ANIMALS, R.string.template_octopus_scene, R.drawable.template_octopus_scene, true),
    DUCK(TemplateCategory.ANIMALS, R.string.template_duck, R.drawable.template_duck),
    DUCK_SCENE(TemplateCategory.ANIMALS, R.string.template_duck_scene, R.drawable.template_duck_scene, true),
    BEE(TemplateCategory.ANIMALS, R.string.template_bee, R.drawable.template_bee),
    BEE_SCENE(TemplateCategory.ANIMALS, R.string.template_bee_scene, R.drawable.template_bee_scene, true),
    SEAHORSE(TemplateCategory.ANIMALS, R.string.template_seahorse, R.drawable.template_seahorse),
    SEAHORSE_SCENE(TemplateCategory.ANIMALS, R.string.template_seahorse_scene, R.drawable.template_seahorse_scene, true),
    SUN(TemplateCategory.NATURE, R.string.template_sun, R.drawable.template_sun),
    SUN_SCENE(TemplateCategory.NATURE, R.string.template_sun_scene, R.drawable.template_sun_scene, true),
    TULIP(TemplateCategory.NATURE, R.string.template_tulip, R.drawable.template_tulip),
    TULIP_SCENE(TemplateCategory.NATURE, R.string.template_tulip_scene, R.drawable.template_tulip_scene, true),
    MUSHROOM(TemplateCategory.NATURE, R.string.template_mushroom, R.drawable.template_mushroom),
    MUSHROOM_SCENE(TemplateCategory.NATURE, R.string.template_mushroom_scene, R.drawable.template_mushroom_scene, true),
    OAKLEAF(TemplateCategory.NATURE, R.string.template_oakleaf, R.drawable.template_oakleaf),
    OAKLEAF_SCENE(TemplateCategory.NATURE, R.string.template_oakleaf_scene, R.drawable.template_oakleaf_scene, true),
    ACORN(TemplateCategory.NATURE, R.string.template_acorn, R.drawable.template_acorn),
    ACORN_SCENE(TemplateCategory.NATURE, R.string.template_acorn_scene, R.drawable.template_acorn_scene, true),
    STRAWBERRY(TemplateCategory.NATURE, R.string.template_strawberry, R.drawable.template_strawberry),
    STRAWBERRY_SCENE(TemplateCategory.NATURE, R.string.template_strawberry_scene, R.drawable.template_strawberry_scene, true),
    PUMPKIN(TemplateCategory.NATURE, R.string.template_pumpkin, R.drawable.template_pumpkin),
    PUMPKIN_SCENE(TemplateCategory.NATURE, R.string.template_pumpkin_scene, R.drawable.template_pumpkin_scene, true),
    CACTUS(TemplateCategory.NATURE, R.string.template_cactus, R.drawable.template_cactus),
    CACTUS_SCENE(TemplateCategory.NATURE, R.string.template_cactus_scene, R.drawable.template_cactus_scene, true),
    SNOWFLAKE(TemplateCategory.NATURE, R.string.template_snowflake, R.drawable.template_snowflake),
    SNOWFLAKE_SCENE(TemplateCategory.NATURE, R.string.template_snowflake_scene, R.drawable.template_snowflake_scene, true),
    WATERLILY(TemplateCategory.NATURE, R.string.template_waterlily, R.drawable.template_waterlily),
    WATERLILY_SCENE(TemplateCategory.NATURE, R.string.template_waterlily_scene, R.drawable.template_waterlily_scene, true),
    MOUNTAIN(TemplateCategory.NATURE, R.string.template_mountain, R.drawable.template_mountain),
    MOUNTAIN_SCENE(TemplateCategory.NATURE, R.string.template_mountain_scene, R.drawable.template_mountain_scene, true),
    WATERFALL(TemplateCategory.NATURE, R.string.template_waterfall, R.drawable.template_waterfall),
    WATERFALL_SCENE(TemplateCategory.NATURE, R.string.template_waterfall_scene, R.drawable.template_waterfall_scene, true),
    SHELL(TemplateCategory.NATURE, R.string.template_shell, R.drawable.template_shell),
    SHELL_SCENE(TemplateCategory.NATURE, R.string.template_shell_scene, R.drawable.template_shell_scene, true),
    SUNFLOWER(TemplateCategory.NATURE, R.string.template_sunflower, R.drawable.template_sunflower),
    SUNFLOWER_SCENE(TemplateCategory.NATURE, R.string.template_sunflower_scene, R.drawable.template_sunflower_scene, true),
    SPROUT(TemplateCategory.NATURE, R.string.template_sprout, R.drawable.template_sprout),
    SPROUT_SCENE(TemplateCategory.NATURE, R.string.template_sprout_scene, R.drawable.template_sprout_scene, true),
    PINE(TemplateCategory.NATURE, R.string.template_pine, R.drawable.template_pine),
    PINE_SCENE(TemplateCategory.NATURE, R.string.template_pine_scene, R.drawable.template_pine_scene, true),
    CHERRIES(TemplateCategory.NATURE, R.string.template_cherries, R.drawable.template_cherries),
    CHERRIES_SCENE(TemplateCategory.NATURE, R.string.template_cherries_scene, R.drawable.template_cherries_scene, true),
    PEAR(TemplateCategory.NATURE, R.string.template_pear, R.drawable.template_pear),
    PEAR_SCENE(TemplateCategory.NATURE, R.string.template_pear_scene, R.drawable.template_pear_scene, true),
    CLUBTAIL(TemplateCategory.DINOSAURS, R.string.template_clubtail, R.drawable.template_clubtail),
    CLUBTAIL_SCENE(TemplateCategory.DINOSAURS, R.string.template_clubtail_scene, R.drawable.template_clubtail_scene, true),
    SAILBACK(TemplateCategory.DINOSAURS, R.string.template_sailback, R.drawable.template_sailback),
    SAILBACK_SCENE(TemplateCategory.DINOSAURS, R.string.template_sailback_scene, R.drawable.template_sailback_scene, true),
    CRESTDUCK(TemplateCategory.DINOSAURS, R.string.template_crestduck, R.drawable.template_crestduck),
    CRESTDUCK_SCENE(TemplateCategory.DINOSAURS, R.string.template_crestduck_scene, R.drawable.template_crestduck_scene, true),
    DOMEHEAD(TemplateCategory.DINOSAURS, R.string.template_domehead, R.drawable.template_domehead),
    DOMEHEAD_SCENE(TemplateCategory.DINOSAURS, R.string.template_domehead_scene, R.drawable.template_domehead_scene, true),
    FANHORN(TemplateCategory.DINOSAURS, R.string.template_fanhorn, R.drawable.template_fanhorn),
    FANHORN_SCENE(TemplateCategory.DINOSAURS, R.string.template_fanhorn_scene, R.drawable.template_fanhorn_scene, true),
    SWIFTRUNNER(TemplateCategory.DINOSAURS, R.string.template_swiftrunner, R.drawable.template_swiftrunner),
    SWIFTRUNNER_SCENE(TemplateCategory.DINOSAURS, R.string.template_swiftrunner_scene, R.drawable.template_swiftrunner_scene, true),
    LONGCLAW(TemplateCategory.DINOSAURS, R.string.template_longclaw, R.drawable.template_longclaw),
    LONGCLAW_SCENE(TemplateCategory.DINOSAURS, R.string.template_longclaw_scene, R.drawable.template_longclaw_scene, true),
    FANTAIL(TemplateCategory.DINOSAURS, R.string.template_fantail, R.drawable.template_fantail),
    FANTAIL_SCENE(TemplateCategory.DINOSAURS, R.string.template_fantail_scene, R.drawable.template_fantail_scene, true),
    DOUBLECREST(TemplateCategory.DINOSAURS, R.string.template_doublecrest, R.drawable.template_doublecrest),
    DOUBLECREST_SCENE(TemplateCategory.DINOSAURS, R.string.template_doublecrest_scene, R.drawable.template_doublecrest_scene, true),
    HIGHNECK(TemplateCategory.DINOSAURS, R.string.template_highneck, R.drawable.template_highneck),
    HIGHNECK_SCENE(TemplateCategory.DINOSAURS, R.string.template_highneck_scene, R.drawable.template_highneck_scene, true),
    WHIPTAIL(TemplateCategory.DINOSAURS, R.string.template_whiptail, R.drawable.template_whiptail),
    WHIPTAIL_SCENE(TemplateCategory.DINOSAURS, R.string.template_whiptail_scene, R.drawable.template_whiptail_scene, true),
    BACKSPIKES(TemplateCategory.DINOSAURS, R.string.template_backspikes, R.drawable.template_backspikes),
    BACKSPIKES_SCENE(TemplateCategory.DINOSAURS, R.string.template_backspikes_scene, R.drawable.template_backspikes_scene, true),
    ARMORBACK(TemplateCategory.DINOSAURS, R.string.template_armorback, R.drawable.template_armorback),
    ARMORBACK_SCENE(TemplateCategory.DINOSAURS, R.string.template_armorback_scene, R.drawable.template_armorback_scene, true),
    FANCREST(TemplateCategory.DINOSAURS, R.string.template_fancrest, R.drawable.template_fancrest),
    FANCREST_SCENE(TemplateCategory.DINOSAURS, R.string.template_fancrest_scene, R.drawable.template_fancrest_scene, true),
    PARROTBEAK(TemplateCategory.DINOSAURS, R.string.template_parrotbeak, R.drawable.template_parrotbeak),
    PARROTBEAK_SCENE(TemplateCategory.DINOSAURS, R.string.template_parrotbeak_scene, R.drawable.template_parrotbeak_scene, true),
    THUMBSPIKE(TemplateCategory.DINOSAURS, R.string.template_thumbspike, R.drawable.template_thumbspike),
    THUMBSPIKE_SCENE(TemplateCategory.DINOSAURS, R.string.template_thumbspike_scene, R.drawable.template_thumbspike_scene, true),
    HORNNOSE(TemplateCategory.DINOSAURS, R.string.template_hornnose, R.drawable.template_hornnose),
    HORNNOSE_SCENE(TemplateCategory.DINOSAURS, R.string.template_hornnose_scene, R.drawable.template_hornnose_scene, true),
    FEATHERWING(TemplateCategory.DINOSAURS, R.string.template_featherwing, R.drawable.template_featherwing),
    FEATHERWING_SCENE(TemplateCategory.DINOSAURS, R.string.template_featherwing_scene, R.drawable.template_featherwing_scene, true),
    CRESCENT(TemplateCategory.SPACE, R.string.template_crescent, R.drawable.template_crescent),
    CRESCENT_SCENE(TemplateCategory.SPACE, R.string.template_crescent_scene, R.drawable.template_crescent_scene, true),
    COMET(TemplateCategory.SPACE, R.string.template_comet, R.drawable.template_comet),
    COMET_SCENE(TemplateCategory.SPACE, R.string.template_comet_scene, R.drawable.template_comet_scene, true),
    EARTH(TemplateCategory.SPACE, R.string.template_earth, R.drawable.template_earth),
    EARTH_SCENE(TemplateCategory.SPACE, R.string.template_earth_scene, R.drawable.template_earth_scene, true),
    CRATERMOON(TemplateCategory.SPACE, R.string.template_cratermoon, R.drawable.template_cratermoon),
    CRATERMOON_SCENE(TemplateCategory.SPACE, R.string.template_cratermoon_scene, R.drawable.template_cratermoon_scene, true),
    SATELLITE(TemplateCategory.SPACE, R.string.template_satellite, R.drawable.template_satellite),
    SATELLITE_SCENE(TemplateCategory.SPACE, R.string.template_satellite_scene, R.drawable.template_satellite_scene, true),
    TELESCOPE(TemplateCategory.SPACE, R.string.template_telescope, R.drawable.template_telescope),
    TELESCOPE_SCENE(TemplateCategory.SPACE, R.string.template_telescope_scene, R.drawable.template_telescope_scene, true),
    OBSERVATORY(TemplateCategory.SPACE, R.string.template_observatory, R.drawable.template_observatory),
    OBSERVATORY_SCENE(TemplateCategory.SPACE, R.string.template_observatory_scene, R.drawable.template_observatory_scene, true),
    CAPSULE(TemplateCategory.SPACE, R.string.template_capsule, R.drawable.template_capsule),
    CAPSULE_SCENE(TemplateCategory.SPACE, R.string.template_capsule_scene, R.drawable.template_capsule_scene, true),
    LANDER(TemplateCategory.SPACE, R.string.template_lander, R.drawable.template_lander),
    LANDER_SCENE(TemplateCategory.SPACE, R.string.template_lander_scene, R.drawable.template_lander_scene, true),
    SHUTTLE(TemplateCategory.SPACE, R.string.template_shuttle, R.drawable.template_shuttle),
    SHUTTLE_SCENE(TemplateCategory.SPACE, R.string.template_shuttle_scene, R.drawable.template_shuttle_scene, true),
    STATION(TemplateCategory.SPACE, R.string.template_station, R.drawable.template_station),
    STATION_SCENE(TemplateCategory.SPACE, R.string.template_station_scene, R.drawable.template_station_scene, true),
    GALAXY(TemplateCategory.SPACE, R.string.template_galaxy, R.drawable.template_galaxy),
    GALAXY_SCENE(TemplateCategory.SPACE, R.string.template_galaxy_scene, R.drawable.template_galaxy_scene, true),
    MARS(TemplateCategory.SPACE, R.string.template_mars, R.drawable.template_mars),
    MARS_SCENE(TemplateCategory.SPACE, R.string.template_mars_scene, R.drawable.template_mars_scene, true),
    CONSTELLATION(TemplateCategory.SPACE, R.string.template_constellation, R.drawable.template_constellation),
    CONSTELLATION_SCENE(TemplateCategory.SPACE, R.string.template_constellation_scene, R.drawable.template_constellation_scene, true),
    MOONBASE(TemplateCategory.SPACE, R.string.template_moonbase, R.drawable.template_moonbase),
    MOONBASE_SCENE(TemplateCategory.SPACE, R.string.template_moonbase_scene, R.drawable.template_moonbase_scene, true),
    DISH(TemplateCategory.SPACE, R.string.template_dish, R.drawable.template_dish),
    DISH_SCENE(TemplateCategory.SPACE, R.string.template_dish_scene, R.drawable.template_dish_scene, true),
    HELMET(TemplateCategory.SPACE, R.string.template_helmet, R.drawable.template_helmet),
    HELMET_SCENE(TemplateCategory.SPACE, R.string.template_helmet_scene, R.drawable.template_helmet_scene, true),
    ASTEROID(TemplateCategory.SPACE, R.string.template_asteroid, R.drawable.template_asteroid),
    ASTEROID_SCENE(TemplateCategory.SPACE, R.string.template_asteroid_scene, R.drawable.template_asteroid_scene, true),
    CAR(TemplateCategory.VEHICLES, R.string.template_car, R.drawable.template_car),
    CAR_SCENE(TemplateCategory.VEHICLES, R.string.template_car_scene, R.drawable.template_car_scene, true),
    BUS(TemplateCategory.VEHICLES, R.string.template_bus, R.drawable.template_bus),
    BUS_SCENE(TemplateCategory.VEHICLES, R.string.template_bus_scene, R.drawable.template_bus_scene, true),
    BICYCLE(TemplateCategory.VEHICLES, R.string.template_bicycle, R.drawable.template_bicycle),
    BICYCLE_SCENE(TemplateCategory.VEHICLES, R.string.template_bicycle_scene, R.drawable.template_bicycle_scene, true),
    FIREENGINE(TemplateCategory.VEHICLES, R.string.template_fireengine, R.drawable.template_fireengine),
    FIREENGINE_SCENE(TemplateCategory.VEHICLES, R.string.template_fireengine_scene, R.drawable.template_fireengine_scene, true),
    PLANE(TemplateCategory.VEHICLES, R.string.template_plane, R.drawable.template_plane),
    PLANE_SCENE(TemplateCategory.VEHICLES, R.string.template_plane_scene, R.drawable.template_plane_scene, true),
    HELICOPTER(TemplateCategory.VEHICLES, R.string.template_helicopter, R.drawable.template_helicopter),
    HELICOPTER_SCENE(TemplateCategory.VEHICLES, R.string.template_helicopter_scene, R.drawable.template_helicopter_scene, true),
    FERRY(TemplateCategory.VEHICLES, R.string.template_ferry, R.drawable.template_ferry),
    FERRY_SCENE(TemplateCategory.VEHICLES, R.string.template_ferry_scene, R.drawable.template_ferry_scene, true),
    DUMPTRUCK(TemplateCategory.VEHICLES, R.string.template_dumptruck, R.drawable.template_dumptruck),
    DUMPTRUCK_SCENE(TemplateCategory.VEHICLES, R.string.template_dumptruck_scene, R.drawable.template_dumptruck_scene, true),
    EXCAVATOR(TemplateCategory.VEHICLES, R.string.template_excavator, R.drawable.template_excavator),
    EXCAVATOR_SCENE(TemplateCategory.VEHICLES, R.string.template_excavator_scene, R.drawable.template_excavator_scene, true),
    TRAM(TemplateCategory.VEHICLES, R.string.template_tram, R.drawable.template_tram),
    TRAM_SCENE(TemplateCategory.VEHICLES, R.string.template_tram_scene, R.drawable.template_tram_scene, true),
    SCOOTER(TemplateCategory.VEHICLES, R.string.template_scooter, R.drawable.template_scooter),
    SCOOTER_SCENE(TemplateCategory.VEHICLES, R.string.template_scooter_scene, R.drawable.template_scooter_scene, true),
    SUBMARINE(TemplateCategory.VEHICLES, R.string.template_submarine, R.drawable.template_submarine),
    SUBMARINE_SCENE(TemplateCategory.VEHICLES, R.string.template_submarine_scene, R.drawable.template_submarine_scene, true),
    CANOE(TemplateCategory.VEHICLES, R.string.template_canoe, R.drawable.template_canoe),
    CANOE_SCENE(TemplateCategory.VEHICLES, R.string.template_canoe_scene, R.drawable.template_canoe_scene, true),
    CABLECAR(TemplateCategory.VEHICLES, R.string.template_cablecar, R.drawable.template_cablecar),
    CABLECAR_SCENE(TemplateCategory.VEHICLES, R.string.template_cablecar_scene, R.drawable.template_cablecar_scene, true),
    MIXER(TemplateCategory.VEHICLES, R.string.template_mixer, R.drawable.template_mixer),
    MIXER_SCENE(TemplateCategory.VEHICLES, R.string.template_mixer_scene, R.drawable.template_mixer_scene, true),
    SNOWPLOW(TemplateCategory.VEHICLES, R.string.template_snowplow, R.drawable.template_snowplow),
    SNOWPLOW_SCENE(TemplateCategory.VEHICLES, R.string.template_snowplow_scene, R.drawable.template_snowplow_scene, true),
    DELIVERY(TemplateCategory.VEHICLES, R.string.template_delivery, R.drawable.template_delivery),
    DELIVERY_SCENE(TemplateCategory.VEHICLES, R.string.template_delivery_scene, R.drawable.template_delivery_scene, true),
    AIRSHIP(TemplateCategory.VEHICLES, R.string.template_airship, R.drawable.template_airship),
    AIRSHIP_SCENE(TemplateCategory.VEHICLES, R.string.template_airship_scene, R.drawable.template_airship_scene, true);

    suspend fun writePage(context: Context, destination: File) {
        val source = createBitmap(768, 1024)
        try {
            source.eraseColor(Color.WHITE)
            requireNotNull(ResourcesCompat.getDrawable(context.resources, drawing, context.theme)).mutate().apply {
                setBounds(0, 0, source.width, source.height)
                draw(Canvas(source))
            }
            val page = ColoringPageProcessor.blackAndWhite(source)
            try { writePng(destination, page) } finally { page.recycle() }
        } finally { source.recycle() }
    }
}

// A null catalog entry identifies a local copy of the parent's published drawing.
internal data class TemplateSession(val page: ColoringTemplate?, val file: File, val atFinish: Boolean)

internal class TemplateSessions(private val context: Context) {
    private val directory = File(context.filesDir, "template_paintings")
    private val prefs = context.getSharedPreferences("template_painting", Context.MODE_PRIVATE)
    private val opening = Mutex()
    private val mutableActive = MutableStateFlow(restore())
    val active = mutableActive.asStateFlow()

    private fun restore(): TemplateSession? {
        val id = prefs.getString("id", null) ?: return null
        val key = prefs.getString("page", null)
        val page = ColoringTemplate.entries.find { it.name == key }
        val file = if (runCatching { UUID.fromString(id).toString() }.getOrNull() == id) File(directory, "$id.page.png") else null
        if ((page != null || key == PhonePage.KEY) && file != null && file.isFile)
            return TemplateSession(page, file, prefs.getBoolean("finish", false))
        prefs.edit { clear() }
        return null
    }

    suspend fun open(page: ColoringTemplate?) = opening.withLock {
        check(active.value == null)
        val id = UUID.randomUUID().toString()
        val file = File(directory, "$id.page.png")
        var published = false
        try {
            withContext(Dispatchers.IO) {
                if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) throw IOException("Template folder unavailable")
                if (page == null) PhonePage.write(context, file) else page.writePage(context, file)
            }
            prefs.edit { putString("id", id); putString("page", page?.name ?: PhonePage.KEY); putBoolean("finish", false) }
            mutableActive.value = TemplateSession(page, file, false)
            published = true
        } finally { if (!published) file.delete() }
    }

    fun showFinish(finish: Boolean) {
        val current = active.value ?: return
        prefs.edit { putBoolean("finish", finish) }
        mutableActive.value = current.copy(atFinish = finish)
    }

    fun close() {
        val current = active.value ?: return
        prefs.edit { clear() }
        mutableActive.value = null
        paintingDirectory(current.file).deleteRecursively()
        current.file.delete()
    }
}
