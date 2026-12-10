package com.go2d.test

import com.go2d.core.math.Color
import com.go2d.core.math.Easing
import com.go2d.core.math.Vector2
import com.go2d.core.test.Assert
import com.go2d.core.test.TestRegistry
import com.go2d.engine.animation.AnimationClip
import com.go2d.engine.animation.AnimationEvent
import com.go2d.engine.animation.BlendTree1D
import com.go2d.engine.animation.Bone
import com.go2d.engine.animation.BoneTrack
import com.go2d.engine.animation.FloatInterpolator
import com.go2d.engine.animation.Pose
import com.go2d.engine.animation.Skeleton
import com.go2d.engine.animation.SkeletonAnimation
import com.go2d.engine.animation.SkeletonPlayer
import com.go2d.engine.animation.SpriteSheet
import com.go2d.engine.animation.State
import com.go2d.engine.animation.Track
import com.go2d.engine.animation.Transition
import com.go2d.engine.animation.Vector2Interpolator
import com.go2d.engine.animation.AnimationStateMachine
import com.go2d.engine.animation.ParamOperator
import com.go2d.engine.render.TextureRegion

fun registerAnimationTests() {
    TestRegistry.suite("engine.animation.tracks") {
        test("float track interpolates and clamps") {
            val track = Track<Float>("x", FloatInterpolator)
            track.add(0f, 0f)
            track.add(1f, 10f)
            Assert.assertEquals(0f, track.sample(-1f)!!, 1e-6f)
            Assert.assertEquals(10f, track.sample(2f)!!, 1e-6f)
            Assert.assertEquals(5f, track.sample(0.5f)!!, 1e-5f)
            Assert.assertEquals(1f, track.duration(), 1e-6f)
        }

        test("easing is applied between keys") {
            val track = Track<Float>("x", FloatInterpolator)
            track.add(0f, 0f, "linear")
            track.add(1f, 1f, "quadOut")
            val eased = track.sample(0.5f)!!
            Assert.assertEquals(0.75f, eased, 1e-5f)
        }

        test("vector track interpolates") {
            val track = Track<Vector2>("pos", Vector2Interpolator)
            track.add(0f, Vector2(0f, 0f))
            track.add(1f, Vector2(10f, 20f))
            val v = track.sample(0.25f)!!
            Assert.assertEquals(2.5f, v.x, 1e-5f)
            Assert.assertEquals(5f, v.y, 1e-5f)
        }

        test("clip samples all tracks and fires events") {
            val clip = AnimationClip("walk", 1f, true, 30f)
            clip.addTrack(Track<Float>("x", FloatInterpolator).also { it.add(0f, 0f); it.add(1f, 10f) })
            clip.addTrack(Track<Color>("tint", com.go2d.engine.animation.ColorInterpolator).also {
                it.add(0f, Color.WHITE); it.add(1f, Color.BLACK)
            })
            clip.addEvent(AnimationEvent("footstep", 0.25f))
            clip.addEvent(AnimationEvent("footstep", 0.75f))
            val sample = clip.sample(0.5f)
            Assert.assertEquals(2, sample.size)
            Assert.assertEquals(5f, sample["x"] as Float, 1e-5f)
            val events = clip.eventsBetween(0f, 0.5f)
            Assert.assertEquals(1, events.size)
            Assert.assertEquals("footstep", events[0].name)
        }

        test("clip serialize round trip") {
            val clip = AnimationClip("run", 2f, false, 24f)
            clip.addTrack(Track<Float>("x", FloatInterpolator).also { it.add(0f, 1f); it.add(2f, 3f) })
            clip.addTrack(Track<Vector2>("pos", Vector2Interpolator).also {
                it.add(0f, Vector2(0f, 0f)); it.add(1f, Vector2(1f, 1f))
            })
            clip.addEvent(AnimationEvent("hit", 0.5f, "sword"))
            val back = AnimationClip.deserialize(clip.serialize())
            Assert.assertNotNull(back)
            Assert.assertEquals("run", back!!.name)
            Assert.assertEquals(2, back.tracks.size)
            Assert.assertEquals(1, back.events.size)
            Assert.assertEquals(2f, back.duration, 1e-6f)
            Assert.assertFalse(back.loop)
        }
    }

    TestRegistry.suite("engine.animation.state") {
        test("state machine plays and transitions on a condition") {
            val idle = AnimationClip("idle", 1f)
            idle.addTrack(Track<Float>("speed", FloatInterpolator).also { it.add(0f, 0f) })
            val run = AnimationClip("run", 1f)
            run.addTrack(Track<Float>("speed", FloatInterpolator).also { it.add(0f, 10f) })

            val sm = AnimationStateMachine()
            sm.addState(State("idle", idle).also {
                it.addTransition(Transition("idle", "run", 0.1f, "moving", ParamOperator.EQUALS, floatValue = 1f))
            })
            sm.addState(State("run", run))
            sm.defineFloat("moving", 0f)
            sm.play("idle")
            Assert.assertEquals("idle", sm.currentStateName)
            sm.update(0.5f)
            Assert.assertEquals(0f, (sm.update(0f)["speed"] as Float), 1e-6f)

            sm.setFloat("moving", 1f)
            sm.update(0.05f)
            Assert.assertEquals("run", sm.currentStateName, "transition should have fired")
            Assert.assertTrue(sm.isTransitioning)
            sm.update(1f)
            Assert.assertFalse(sm.isTransitioning)
            Assert.assertEquals(10f, (sm.update(0f)["speed"] as Float), 1e-6f)
        }

        test("cross-fade blends the two states") {
            val a = AnimationClip("a", 1f)
            a.addTrack(Track<Float>("v", FloatInterpolator).also { it.add(0f, 0f) })
            val b = AnimationClip("b", 1f)
            b.addTrack(Track<Float>("v", FloatInterpolator).also { it.add(0f, 10f) })
            val sm = AnimationStateMachine()
            sm.addState(State("a", a))
            sm.addState(State("b", b))
            sm.play("a")
            sm.update(0f)
            sm.play("b", fade = 0.5f)
            sm.update(0.25f)
            val v = sm.update(0f)["v"] as Float
            Assert.assertTrue(v in 4f..6f, "expected mid-blend, got $v")
        }

        test("blend tree blends by threshold") {
            val a = AnimationClip("a", 1f)
            a.addTrack(Track<Float>("v", FloatInterpolator).also { it.add(0f, 0f) })
            val b = AnimationClip("b", 1f)
            b.addTrack(Track<Float>("v", FloatInterpolator).also { it.add(0f, 10f) })
            val tree = BlendTree1D("locomotion")
            tree.add(a, 0f)
            tree.add(b, 1f)
            Assert.assertEquals(2, tree.items.size)
            val out = tree.sample(0.5f, 0f)
            Assert.assertTrue(out.isNotEmpty())
            Assert.assertTrue(out.containsKey("v"))
        }
    }

    TestRegistry.suite("engine.animation.spritesheet") {
        test("frame regions map to the grid") {
            val sheet = SpriteSheet("hero.png", 4, 2, 32, 32, "hero")
            val r0 = sheet.frameRegion(0)
            Assert.assertEquals(0f, r0.u, 1e-6f)
            Assert.assertEquals(0f, r0.v, 1e-6f)
            Assert.assertEquals(0.25f, r0.u2, 1e-6f)
            Assert.assertEquals(0.5f, r0.v2, 1e-6f)
            val r5 = sheet.frameRegion(5)
            Assert.assertEquals(0.5f, r5.u, 1e-6f)
            Assert.assertEquals(0.5f, r5.v, 1e-6f)
            Assert.assertEquals(32, r5.width)
            Assert.assertEquals(32, r5.height)
        }

        test("named animation samples the right frame") {
            val sheet = SpriteSheet("hero.png", 4, 2, 32, 32, "hero")
            sheet.addAnimation("run", 0, 7, 12f, true)
            Assert.assertEquals(8, sheet.animation("run")!!.frameCount)
            Assert.assertEquals(8f / 12f, sheet.duration("run"), 1e-5f)
            Assert.assertEquals(0, sheet.frameIndexAt("run", 0f))
            Assert.assertEquals(2, sheet.frameIndexAt("run", 2f / 12f))
            val region: TextureRegion = sheet.sample("run", 0f)
            Assert.assertEquals(0f, region.u, 1e-6f)
        }

        test("sprite sheet copy and fromRegions") {
            val sheet = SpriteSheet("hero.png", 4, 2, 32, 32, "hero")
            sheet.addAnimation("run", 0, 7, 12f, true)
            val copy = sheet.copy()
            Assert.assertEquals("hero.png", copy.textureId)
            Assert.assertEquals(4, copy.columns)
            Assert.assertEquals(12f, copy.animation("run")!!.fps, 1e-6f)
            Assert.assertEquals(8, copy.animation("run")!!.frameCount)

            val regions = listOf(
                TextureRegion("a.png", 0f, 0f, 0.5f, 0.5f, 16, 16),
                TextureRegion("a.png", 0.5f, 0f, 1f, 0.5f, 16, 16)
            )
            val built = SpriteSheet.fromRegions("a.png", regions, "built")
            Assert.assertEquals(2, built.totalFrames())
            Assert.assertEquals(16, built.frameWidth)
            Assert.assertNotNull(built.animation("default"))
        }
    }

    TestRegistry.suite("engine.animation.skeleton") {
        test("world transforms compose parent transforms") {
            val skeleton = Skeleton("test")
            skeleton.addBone(Bone("root", -1, Vector2(1f, 0f), 0f, 1f))
            skeleton.addBone(Bone("child", 0, Vector2(0f, 2f), 0f, 1f))
            val pose = skeleton.bindPose()
            val out = Array(2) { com.go2d.core.math.Transform2() }
            skeleton.worldTransforms(pose, out)
            Assert.assertEquals(1f, out[0].position.x, 1e-6f)
            Assert.assertEquals(1f, out[1].position.x, 1e-6f)
            Assert.assertEquals(2f, out[1].position.y, 1e-6f)
        }

        test("pose lerp blends transforms") {
            val skeleton = Skeleton("test")
            skeleton.addBone(Bone("root"))
            val a = skeleton.bindPose()
            val b = skeleton.bindPose()
            b.transforms[0].position.set(10f, 0f)
            val mid = Pose(1)
            mid.lerp(a, b, 0.5f)
            Assert.assertEquals(5f, mid.transforms[0].position.x, 1e-5f)
        }

        test("skeleton serialize round trip + humanoid factory") {
            val skeleton = Skeleton("test")
            skeleton.addBone(Bone("root", -1, Vector2(0f, 0f), 0f, 1f))
            skeleton.addBone(Bone("child", 0, Vector2(0f, 1f), 15f, 1f))
            val back = Skeleton.deserialize(skeleton.serialize())
            Assert.assertNotNull(back)
            Assert.assertEquals(2, back!!.boneCount())
            Assert.assertEquals(0, back.boneIndex("root"))
            Assert.assertEquals(15f, back.bone("child")!!.rotationDeg, 1e-6f)
            val humanoid = Skeleton.humanoid()
            Assert.assertTrue(humanoid.boneCount() >= 5, "humanoid skeleton too small: ${humanoid.boneCount()}")
            Assert.assertNotNull(humanoid.bone("root"))
        }

        test("skeleton player advances time and loops") {
            val skeleton = Skeleton.humanoid()
            val player = SkeletonPlayer(skeleton)
            val anim = SkeletonAnimation("idle", 1f, true)
            anim.addTrack(BoneTrack("root", "rotationDeg",
                Track<Float>("root.rotationDeg", FloatInterpolator).also { it.add(0f, 0f); it.add(1f, 90f) }))
            player.loadAnimation(anim)
            player.update(0.5f)
            Assert.assertTrue(player.time >= 0.5f)
            val pose = player.update(0.6f)
            Assert.assertTrue(player.time < 1.6f)
            Assert.assertNotNull(pose)
            Assert.assertTrue(pose.transforms.isNotEmpty())
        }
    }
}
