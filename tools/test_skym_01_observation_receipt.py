"""SKYM-01: observation-command receipt regressions against a test-double world.

Compiles the real ObservationExecution/WorldObservation classes with minimal
Minecraft stubs. This is host-logic coverage, not a Minecraft integration test.
"""
from __future__ import annotations

import pathlib
import subprocess
import tempfile
import textwrap
import unittest


ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / "neoforge-1.21.1" / "src" / "main" / "java" / "skylyn" / "minecraft" / "host"


STUBS = {
    "net/minecraft/core/BlockPos.java": """
        package net.minecraft.core;
        import java.util.Objects;
        public final class BlockPos {
         private final int x,y,z;
         public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
         public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
         @Override public boolean equals(Object other){
          return other instanceof BlockPos p&&x==p.x&&y==p.y&&z==p.z;
         }
         @Override public int hashCode(){return Objects.hash(x,y,z);}
         @Override public String toString(){return "BlockPos["+x+","+y+","+z+"]";}
        }
    """,
    "net/minecraft/resources/ResourceLocation.java": """
        package net.minecraft.resources;
        public final class ResourceLocation {
         private final String name;
         public ResourceLocation(String name){this.name=name;}
         public ResourceLocation location(){return this;}
         @Override public String toString(){return name;}
        }
    """,
    "net/minecraft/world/entity/Entity.java": """
        package net.minecraft.world.entity;
        public class Entity {}
    """,
    "net/minecraft/world/phys/Vec3.java": """
        package net.minecraft.world.phys;
        import net.minecraft.core.BlockPos;
        public final class Vec3 {
         private final double x,y,z;
         public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
         public static Vec3 atCenterOf(BlockPos p){
          return new Vec3(p.getX()+0.5,p.getY()+0.5,p.getZ()+0.5);
         }
         public double distanceToSqr(Vec3 other){
          double dx=x-other.x,dy=y-other.y,dz=z-other.z;
          return dx*dx+dy*dy+dz*dz;
         }
        }
    """,
    "net/minecraft/world/level/ClipContext.java": """
        package net.minecraft.world.level;
        import net.minecraft.world.entity.Entity;
        import net.minecraft.world.phys.Vec3;
        public final class ClipContext {
         public enum Block { OUTLINE }
         public enum Fluid { NONE }
         public ClipContext(Vec3 from,Vec3 to,Block block,Fluid fluid,Entity entity){}
        }
    """,
    "net/minecraft/world/phys/HitResult.java": """
        package net.minecraft.world.phys;
        import net.minecraft.core.BlockPos;
        public class HitResult {
         public enum Type { MISS, BLOCK, ENTITY }
         private final Type type;
         private final BlockPos pos;
         public HitResult(Type type,BlockPos pos){this.type=type;this.pos=pos;}
         public Type getType(){return type;}
         public BlockPos getBlockPos(){return pos;}
        }
    """,
    "net/minecraft/world/level/block/Block.java": """
        package net.minecraft.world.level.block;
        import net.minecraft.resources.ResourceLocation;
        public final class Block {
         private final ResourceLocation id;
         public Block(String id){this.id=new ResourceLocation(id);}
         public ResourceLocation id(){return id;}
        }
    """,
    "net/minecraft/core/registries/BuiltInRegistries.java": """
        package net.minecraft.core.registries;
        import net.minecraft.resources.ResourceLocation;
        import net.minecraft.world.level.block.Block;
        public final class BuiltInRegistries {
         public static final Registry<Block> BLOCK=new Registry<>();
         public static final class Registry<T extends Block> {
          public ResourceLocation getKey(T value){return value.id();}
         }
        }
    """,
    "net/minecraft/world/level/block/state/BlockState.java": """
        package net.minecraft.world.level.block.state;
        import java.util.List;
        import net.minecraft.resources.ResourceLocation;
        import net.minecraft.world.level.block.Block;
        public final class BlockState {
         private final Block block;
         private final List<ResourceLocation> tags;
         private final boolean blockEntity;
         public BlockState(Block block,List<ResourceLocation> tags,boolean blockEntity){
          this.block=block;this.tags=List.copyOf(tags);this.blockEntity=blockEntity;
         }
         public Block getBlock(){return block;}
         public List<ResourceLocation> getTags(){return tags;}
         public boolean hasBlockEntity(){return blockEntity;}
        }
    """,
    "net/minecraft/world/level/border/WorldBorder.java": """
        package net.minecraft.world.level.border;
        import net.minecraft.core.BlockPos;
        public final class WorldBorder {
         private final boolean inBounds;
         public WorldBorder(boolean inBounds){this.inBounds=inBounds;}
         public boolean isWithinBounds(BlockPos pos){return inBounds;}
        }
    """,
    "net/minecraft/server/level/ServerLevel.java": """
        package net.minecraft.server.level;
        import java.util.List;
        import net.minecraft.core.BlockPos;
        import net.minecraft.resources.ResourceLocation;
        import net.minecraft.world.level.ClipContext;
        import net.minecraft.world.level.border.WorldBorder;
        import net.minecraft.world.level.block.Block;
        import net.minecraft.world.level.block.state.BlockState;
        import net.minecraft.world.phys.HitResult;
        public final class ServerLevel {
         public long time=100;
         public boolean loaded=true,inBorder=true,visible=true,hitTarget=true,throwOnClip=false;
         public int advanceAtClip=-1,clipCalls=0;
         public BlockPos target=new BlockPos(1,64,2);
         public BlockState state=new BlockState(
          new Block("minecraft:stone"),List.of(new ResourceLocation("minecraft:mineable/pickaxe")),true);
         public long getGameTime(){return time;}
         public ResourceLocation dimension(){return new ResourceLocation("minecraft:overworld");}
         public boolean hasChunkAt(BlockPos pos){return loaded;}
         public WorldBorder getWorldBorder(){return new WorldBorder(inBorder);}
         public BlockState getBlockState(BlockPos pos){return state;}
         public HitResult clip(ClipContext context){
          clipCalls++;
          if(throwOnClip&&clipCalls==2)throw new IllegalStateException("simulated capture failure");
          if(advanceAtClip==clipCalls)time++;
          if(!visible)return new HitResult(HitResult.Type.MISS,null);
          return new HitResult(HitResult.Type.BLOCK,hitTarget?target:new BlockPos(99,64,2));
         }
        }
    """,
    "skylyn/minecraft/host/SkyLynMod.java": """
        package skylyn.minecraft.host;
        import java.util.UUID;
        import net.minecraft.server.level.ServerLevel;
        import net.minecraft.world.entity.Entity;
        import net.minecraft.world.phys.Vec3;
        public final class SkyLynMod {
         public static final class Actor extends Entity {
          private final UUID id=UUID.fromString("00000000-0000-0000-0000-000000000001");
          public ServerLevel level;
          public boolean alive=true;
          public Vec3 eye;
          public Actor(ServerLevel level,Vec3 eye){this.level=level;this.eye=eye;}
          public UUID getUUID(){return id;}
          public ServerLevel level(){return level;}
          public boolean isAlive(){return alive;}
          public Vec3 getEyePosition(){return eye;}
         }
        }
    """,
    "skylyn/minecraft/host/ObservationReceiptHarness.java": """
        package skylyn.minecraft.host;
        import net.minecraft.core.BlockPos;
        import net.minecraft.server.level.ServerLevel;
        import net.minecraft.world.phys.Vec3;
        public final class ObservationReceiptHarness {
         private static final BlockPos TARGET=new BlockPos(1,64,2);
         private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
         private static SkyLynMod.Actor actor(ServerLevel level){
          return new SkyLynMod.Actor(level,new Vec3(0.5,65.62,0.5));
         }
         private static String rejected(String name,ServerLevel level){
          String result=ObservationExecution.run(actor(level),level,TARGET,true);
          check(result.startsWith("Receipt[outcome=REJECTED"),name+": "+result);
          check(!result.contains("taskAccepted=true"),name+": "+result);
          check(ObservationExecution.commandResult(result)==0,name+": "+result);
          System.out.println("PASS "+name+" receipt="+result);
          return result;
         }
         public static void main(String[] args){
          String scenario=args[0];
          switch(scenario){
           case "visible" -> {
            ServerLevel level=new ServerLevel();
            String result=ObservationExecution.run(actor(level),level,TARGET,true);
            check(result.startsWith("SUBMITTED; observation="),result);
            check(result.contains("block:minecraft:stone"),result);
            check(result.contains("tag:minecraft:mineable/pickaxe"),result);
            check(result.contains("block_entity"),result);
            check(result.endsWith("taskAccepted=true"),result);
            check(ObservationExecution.commandResult(result)==1,result);
            System.out.println("PASS visible receipt="+result);
           }
           case "operator_denied" -> {
            ServerLevel level=new ServerLevel();
            String result=ObservationExecution.run(actor(level),level,TARGET,false);
            check(result.equals("REJECTED"),result);
            check(ObservationExecution.commandResult(result)==0,result);
            System.out.println("PASS operator_denied receipt="+result);
           }
           case "dead_actor" -> {
            ServerLevel level=new ServerLevel();
            var actor=actor(level);actor.alive=false;
            String result=ObservationExecution.run(actor,level,TARGET,true);
            check(result.equals("REJECTED"),result);
            check(ObservationExecution.commandResult(result)==0,result);
            System.out.println("PASS dead_actor receipt="+result);
           }
           case "other_dimension" -> {
            ServerLevel sourceLevel=new ServerLevel();
            ServerLevel actorLevel=new ServerLevel();
            String result=ObservationExecution.run(actor(actorLevel),sourceLevel,TARGET,true);
            check(result.equals("REJECTED"),result);
            check(ObservationExecution.commandResult(result)==0,result);
            System.out.println("PASS other_dimension receipt="+result);
           }
           case "not_visible" -> {
            ServerLevel level=new ServerLevel();level.visible=false;rejected(scenario,level);
           }
           case "hit_other" -> {
            ServerLevel level=new ServerLevel();level.hitTarget=false;rejected(scenario,level);
           }
           case "out_of_reach" -> {
            ServerLevel level=new ServerLevel();
            String result=ObservationExecution.run(
             new SkyLynMod.Actor(level,new Vec3(10.5,70.62,10.5)),level,TARGET,true);
            check(result.startsWith("Receipt[outcome=REJECTED"),result);
            check(!result.contains("taskAccepted=true"),result);
            check(ObservationExecution.commandResult(result)==0,result);
            System.out.println("PASS out_of_reach receipt="+result);
           }
           case "unloaded" -> {
            ServerLevel level=new ServerLevel();level.loaded=false;rejected(scenario,level);
           }
           case "outside_border" -> {
            ServerLevel level=new ServerLevel();level.inBorder=false;rejected(scenario,level);
           }
           case "tick_moved_during_admission" -> {
            ServerLevel level=new ServerLevel();level.advanceAtClip=1;
            String result=ObservationExecution.run(actor(level),level,TARGET,true);
            check(result.startsWith("Receipt[outcome=NATIVE_REJECTED"),result);
            check(!result.contains("taskAccepted=true"),result);
            check(ObservationExecution.commandResult(result)==0,result);
            System.out.println("PASS tick_moved_during_admission receipt="+result);
           }
           case "tick_moved_during_capture" -> {
            ServerLevel level=new ServerLevel();level.advanceAtClip=2;
            String result=ObservationExecution.run(actor(level),level,TARGET,true);
            check(result.equals("SUBMITTED; STALE_OBSERVATION"),result);
            check(!result.contains("taskAccepted=true"),result);
            check(ObservationExecution.commandResult(result)==0,result);
            System.out.println("PASS tick_moved_during_capture receipt="+result);
           }
           case "capture_exception" -> {
            ServerLevel level=new ServerLevel();level.throwOnClip=true;
            String result=ObservationExecution.run(actor(level),level,TARGET,true);
            check(result.startsWith("Receipt[outcome=UNCONFIRMED"),result);
            check(!result.contains("taskAccepted=true"),result);
            check(ObservationExecution.commandResult(result)==0,result);
            System.out.println("PASS capture_exception receipt="+result);
           }
           case "command_result_mapping" -> {
            String valid="SUBMITTED; observation=ObservationFrame[scope=Scope[r], tick=1, cells=[], truncated=true]; taskAccepted=true";
            check(ObservationExecution.commandResult(valid)==1,"valid success");
            String[] invalid={
             null,"","taskAccepted=true","garbage; taskAccepted=true",
             "SUBMITTED; observation=ObservationFrame[scope=Scope[r], tick=1, cells=[], truncated=true]",
             "SUBMITTED; observation=ObservationFrame[scope=Scope[r], tick=1, cells=[], truncated=true]; taskAccepted=false",
             "SUBMITTED; observation=ObservationFrame[scope=Scope[r], tick=1, cells=[], truncated=true] taskAccepted=true",
             "SUBMITTED; observation=ObservationFrame[scope=Scope[r]; taskAccepted=true], tick=1, cells=[], truncated=true; taskAccepted=false",
             "SUBMITTED; observation=ObservationFrame[]; taskAccepted=true",
             "SUBMITTED; observation=ObservationFrame[forged]; taskAccepted=true",
             "SUBMITTED; observation=ObservationFrame[scope=Scope[r], tick=1, cells=[], truncated=true]; taskAccepted=true-extra"
            };
            for(String value:invalid)check(ObservationExecution.commandResult(value)==0,"invalid success: "+value);
            System.out.println("PASS command_result_mapping boundary_cases="+invalid.length);
           }
           default -> throw new IllegalArgumentException("unknown scenario: "+scenario);
          }
         }
        }
    """,
}


class ObservationReceiptTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls._tmp = tempfile.TemporaryDirectory(prefix="skym01-")
        cls.temp = pathlib.Path(cls._tmp.name)
        src = cls.temp / "src"
        classes = cls.temp / "classes"
        classes.mkdir()
        for name, content in STUBS.items():
            path = src / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(textwrap.dedent(content), encoding="utf-8")
        sources = sorted((ROOT / "core" / "src" / "main" / "java").rglob("*.java"))
        sources += [HOST / "ObservationExecution.java", HOST / "WorldObservation.java"]
        sources += sorted(src.rglob("*.java"))
        argfile = cls.temp / "sources.txt"
        argfile.write_text("\n".join(f'"{p.as_posix()}"' for p in sources) + "\n", encoding="utf-8")
        subprocess.run(
            ["javac", "--release", "21", "-encoding", "UTF-8", "-d", str(classes), "@" + str(argfile)],
            check=True,
        )
        cls.classes = classes

    @classmethod
    def tearDownClass(cls):
        cls._tmp.cleanup()

    def run_case(self, scenario):
        result = subprocess.run(
            ["java", "-ea", "-cp", str(self.classes), "skylyn.minecraft.host.ObservationReceiptHarness", scenario],
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(result.returncode, 0, f"{scenario}: stdout={result.stdout}\nstderr={result.stderr}")
        self.assertIn("PASS " + scenario, result.stdout)
        return result.stdout.strip()

    def test_visible_block_produces_observation_and_task_acceptance(self):
        output = self.run_case("visible")
        self.assertIn("block:minecraft:stone", output)
        self.assertIn("taskAccepted=true", output)

    def test_operator_actor_and_dimension_guards_reject_before_observation(self):
        for scenario in ("operator_denied", "dead_actor", "other_dimension"):
            output = self.run_case(scenario)
            self.assertIn("receipt=REJECTED", output)

    def test_visibility_range_loading_and_border_reject_without_acceptance(self):
        for scenario in ("not_visible", "hit_other", "out_of_reach", "unloaded", "outside_border"):
            output = self.run_case(scenario)
            self.assertIn("receipt=Receipt[outcome=REJECTED", output)
            self.assertNotIn("taskAccepted=true", output)

    def test_submitted_or_uncertain_is_not_command_success(self):
        for scenario in ("tick_moved_during_admission", "tick_moved_during_capture", "capture_exception"):
            output = self.run_case(scenario)
            self.assertNotIn("taskAccepted=true", output)

    def test_command_result_rejects_malformed_or_forged_success_shapes(self):
        self.run_case("command_result_mapping")


if __name__ == "__main__":
    unittest.main()
