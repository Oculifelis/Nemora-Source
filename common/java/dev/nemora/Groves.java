package dev.nemora;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers every wood set and product item from the data files packed in the jar
 * (nemora/woodsets.json and items.json, written by tools/prepare.py from roster.txt).
 * Species, crosses and tree shapes are plain Complicated Trees data and need no code.
 */
public final class Groves {
 public static final String ID="nemora";
 public static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(ID);
 public static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(Registries.BLOCK,ID);
 public static final DeferredRegister<Item> ITEMS=DeferredRegister.create(Registries.ITEM,ID);
 public static final DeferredRegister<CreativeModeTab> TABS=DeferredRegister.create(Registries.CREATIVE_MODE_TAB,ID);
 public static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> PARTICLES=DeferredRegister.create(Registries.PARTICLE_TYPE,ID);
 /** The glowing ring that drifts down from Halo Pine leaves. */
 public static final Supplier<net.minecraft.core.particles.SimpleParticleType> HALO=PARTICLES.register("halo",()->new net.minecraft.core.particles.SimpleParticleType(false));
 public static final String[] PARTS={"log","wood","stripped_log","stripped_wood","planks","leaves","sapling"};

 /** crop is the harvest style (hanging, bark_pods, in_leaves, shed_petals, stripped_bark, none...), cropMode where its block sits
 * (under, side, leaf, or null for none), cropSlow how many times slower than normal it ripens. logLight is the light the logs and wood
  * give off; cycle is "sun" (bark and leaves fade as the sun climbs), "dawn" (they glow at dawn) or null. */
 public record WoodSet(String id,String theme,int glow,boolean fireproof,String product,String soil,String particle,String crop,String cropMode,int cropSlow,int logLight,String cycle,String needs){
  /** False when the tree needs a mod that isn't installed; Complicated Trees then disables its species. */
  public boolean available(){return needs==null||needs.startsWith("c:")||net.neoforged.fml.ModList.get().isLoaded(needs);}
 }
 public static final List<WoodSet> SETS=new ArrayList<>();
 public static final Map<String,Supplier<? extends Block>> BLOCK=new LinkedHashMap<>();
 public static final Map<String,Supplier<? extends Item>> ITEM=new LinkedHashMap<>();
 private static final Map<String,String> STRIP=new HashMap<>();
 private static Map<Block,Block> stripMap;
 private static final Map<String,String> BARK=new HashMap<>();
 private static Map<Block,String> barkMap;
 private static boolean loaded;
 /** How bright Dawnwood glows during the dawn hours. */
 static final int DAWN_LIGHT=12;
 /** How bright Duskthorn's bark glows from sunset into first dark. */
 static final int DUSK_LIGHT=10;

 public static JsonElement read(String path){
  var in=Groves.class.getResourceAsStream("/nemora/"+path);
  if(in==null)throw new IllegalStateException("Nemora is missing nemora/"+path);
  try(var r=new InputStreamReader(in,StandardCharsets.UTF_8)){return JsonParser.parseReader(r);}
  catch(java.io.IOException e){throw new IllegalStateException("Cannot read nemora/"+path,e);}
 }

 private static String str(JsonObject o,String k){return o.has(k)&&!o.get(k).isJsonNull()?o.get(k).getAsString():null;}

 /** Called once from the mod constructor, before the registers are attached to the mod bus. */
 public static void load(){
  if(loaded)return;loaded=true;
  for(JsonElement e:read("woodsets.json").getAsJsonArray()){
   JsonObject o=e.getAsJsonObject();
   var set=new WoodSet(o.get("id").getAsString(),o.get("theme").getAsString(),o.get("glow").getAsInt(),
    o.get("fireproof").getAsBoolean(),o.has("product")&&!o.get("product").isJsonNull()?o.get("product").getAsString():null,o.get("soil").getAsString(),
    str(o,"particle"),str(o,"crop"),str(o,"crop_mode"),o.has("crop_slow")?o.get("crop_slow").getAsInt():1,
    o.has("log_light")?o.get("log_light").getAsInt():0,str(o,"cycle"),str(o,"needs"));
   SETS.add(set);
   register(set);
  }
  JsonArray items=read("items.json").getAsJsonArray();
  for(JsonElement e:items){
   JsonObject o=e.getAsJsonObject();String id=o.get("id").getAsString();boolean food=o.get("food").getAsBoolean();
   ITEM.put(id,ITEMS.register(id,()->Port.item(id,food)));
  }
  TABS.register("groves",()->CreativeModeTab.builder().title(Component.translatable("itemGroup."+ID))
   .icon(()->new ItemStack(ITEM.get(SETS.get(0).id()+"_sapling").get()))
   .displayItems((p,out)->{var hide=hidden();ITEM.forEach((name,i)->{if(!hide.contains(name))out.accept(i.get());});}).build());
  LOG.info("Nemora: {} wood sets, {} items",SETS.size(),ITEM.size());
 }

 /** Item names of trees whose mod is missing, kept out of the creative tab. */
 private static Set<String> hidden(){
  var out=new HashSet<String>();
  for(WoodSet s:SETS)if(!s.available()){for(String part:PARTS)out.add(s.id()+"_"+part);out.add(s.id()+"_crop");}
  return out;
 }

 private static void register(WoodSet s){
  String id=s.id();
  Block pillar=s.fireproof()?Blocks.CRIMSON_STEM:Blocks.OAK_LOG,plank=s.fireproof()?Blocks.CRIMSON_PLANKS:Blocks.OAK_PLANKS;
  for(String part:new String[]{"log","wood","stripped_log","stripped_wood"}){
   String name=id+"_"+part;
   boolean cyc=s.cycle()!=null&&!part.startsWith("stripped");
   block(name,()->{var p=Port.props(pillar,name,s.logLight());
    if(!cyc)return new RotatedPillarBlock(p);
    if("dusk".equals(s.cycle()))return new Cycle.DuskLog(p.lightLevel(st->st.getValue(Cycle.LIT)?Math.max(DUSK_LIGHT,s.logLight()):s.logLight()));
    return "dawn".equals(s.cycle())?new Cycle.DawnLog(p.lightLevel(st->st.getValue(Cycle.LIT)?DAWN_LIGHT:0)):new Cycle.SunLog(p);});
  }
  STRIP.put(id+"_log",id+"_stripped_log");STRIP.put(id+"_wood",id+"_stripped_wood");
  block(id+"_planks",()->new Block(Port.props(plank,id+"_planks",0)));
  String shed="shed_petals".equals(s.crop())&&s.product()!=null?id:null;
  block(id+"_leaves",()->{var p=Port.props(Blocks.OAK_LEAVES,id+"_leaves",s.glow());
   if("sun".equals(s.cycle()))return new Cycle.SunLeaves(p,s.particle(),shed);
   if("dawn".equals(s.cycle()))return new Cycle.DawnLeaves(p.lightLevel(st->st.getValue(Cycle.LIT)?DAWN_LIGHT:0),s.particle(),shed);
   return Port.leaves(p,s.particle(),shed);});
  if("stripped_bark".equals(s.crop())&&s.product()!=null){BARK.put(id+"_log",id);BARK.put(id+"_wood",id);}
  if(s.cropMode()!=null&&s.product()!=null){
   String name=id+"_crop";int slow=Math.max(1,s.cropSlow());boolean falls="falls_when_ripe".equals(s.crop());
   Supplier<? extends Block> crop=switch(s.cropMode()){
    case "side"->BLOCKS.register(name,()->new Crops.Bark(id,slow,falls,Port.props(Blocks.COCOA,name,Math.min(s.glow(),7))));
    case "leaf"->BLOCKS.register(name,()->new Crops.FruitLeaves(id,slow,s.particle(),Port.props(Blocks.OAK_LEAVES,name,s.glow())));
    default->BLOCKS.register(name,()->new Crops.Crop(id,slow,falls,Port.props(Blocks.SWEET_BERRY_BUSH,name,Math.min(s.glow(),7))));
   };
   BLOCK.put(name,crop);
  }
  block(id+"_sapling",()->new GroveSapling(id,s.soil(),Port.props(Blocks.OAK_SAPLING,id+"_sapling",Math.min(s.glow(),7))));
 }

 private static void block(String name,Supplier<? extends Block> factory){
  var b=BLOCKS.register(name,factory);
  BLOCK.put(name,b);
  ITEM.put(name,ITEMS.register(name,()->Port.blockItem(b.get(),name)));
 }

 /** The stripped form of a Groves log or wood, keeping its axis, or null for any other block. */
 public static BlockState stripped(BlockState state){
  if(stripMap==null){
   var m=new HashMap<Block,Block>();
   STRIP.forEach((from,to)->m.put(BLOCK.get(from).get(),BLOCK.get(to).get()));
   stripMap=m;
  }
  Block to=stripMap.get(state.getBlock());
  if(to==null)return null;
  return to.defaultBlockState().setValue(BlockStateProperties.AXIS,state.getValue(BlockStateProperties.AXIS));
 }

 /** The tree whose harvest drops when this Groves log or wood is stripped, or null. */
 public static String barkTree(BlockState state){
  if(barkMap==null){var m=new HashMap<Block,String>();BARK.forEach((b,t)->m.put(BLOCK.get(b).get(),t));barkMap=m;}
  return barkMap.get(state.getBlock());
 }

 private Groves(){}
}
