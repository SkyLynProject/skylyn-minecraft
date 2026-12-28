"""Offline host source contracts; native compilation and gameplay remain separate."""
import pathlib
import unittest
ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / 'neoforge-1.21.1/src/main/java/skylyn/minecraft/host'
class PlannedMineRockContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.resources = (HOST / 'MiningResources.java').read_text()
        cls.session = (HOST / 'MiningSession.java').read_text()
        cls.settlement = (HOST / 'SettlementSession.java').read_text()
    def test_rock_variants_are_exact_and_not_ordinary_sources(self):
        variants = self.resources.split('static String plannedRockOutput(', 1)[1].split('static boolean escapeRock(', 1)[0]
        for block in ('DIORITE', 'GRANITE', 'ANDESITE'):
            self.assertIn(f'if(s.is(Blocks.{block}))return "minecraft:{block.lower()}";', variants)
        self.assertEqual(variants.count('s.is(Blocks.'), 3)
        self.assertIn('s.hasBlockEntity()||!s.getFluidState().isEmpty()', variants)
        self.assertEqual(self.resources.count('plannedRockOutput('), 1)
    def test_planning_and_execution_share_descending_only_classification(self):
        self.assertIn('if(descending){var rock=MiningResources.plannedRockOutput(state);if(rock!=null)return rock;}', self.settlement)
        self.assertIn('if(!stairs&&(surface!=EngineeringKnowledge.Surface.ROCK||MiningResources.plannedRockOutput(state)!=null))', self.settlement)
        self.assertIn('if(stairs&&!MiningResources.excavation(state)&&MiningResources.mineral(state)==null&&MiningResources.plannedRockOutput(state)==null)', self.settlement)
        self.assertIn('MiningResources.plannedRockOutput(seen.state())!=null?mine.assignPlannedMineRock(a,c.pos(),miningPolicy(w),minePermit)', self.settlement)
        self.assertEqual(self.settlement.count('assignPlannedMineRock('), 1)
    def test_special_native_mode_revalidates_permit_and_does_not_extend_other_modes(self):
        self.assertIn('plannedMineRock?MiningResources.plannedRockOutput(original)!=null:excavation?MiningResources.excavation(original):MiningResources.allowed(original)', self.session)
        self.assertIn('return assign(a,p,policy,false,false,false,true,false,permitted);', self.session)
        self.assertIn('return assign(a,p,policy,false,false,true,false,false,permitted);', self.session)
        self.assertEqual(self.session.count('j.excavation,j.plannedMineRock,j.permitted)'), 2)
        self.assertIn('if(!permitted.getAsBoolean()', self.session)
        self.assertIn('j.tool.isCorrectToolForDrops(j.original)', self.session)
        self.assertIn('MiningAuthority.allowed(a,l,p)', self.session)
    def test_stale_project_cannot_authorize_same_coordinate(self):
        self.assertIn('c.offer().target().equals("mine-project:"+project.id()+":"+c.pos().toShortString())', self.settlement)
        self.assertIn('&&project.next().filter(resourceCell(c.pos())::equals).isPresent();', self.settlement)
        self.assertIn('if(!mineCandidateMatches(project,c)||!processLive(w)', self.settlement)
        self.assertIn('&&w.group.mineSite==project&&mineCandidateMatches(project,c)', self.settlement)
    def test_new_rock_is_geometry_not_goal_credit(self):
        self.assertIn('MiningResources.plannedRockOutput(w.resourceExpected)!=null)))gain=0;', self.settlement)
        self.assertIn('w.verifiedMineAdvance=true;', self.settlement)
        self.assertIn('project.observed(project.id(),resourceCell(removed),known(w,removed)&&w.level.getBlockState(removed).isAir())', self.settlement)
        self.assertIn('if(MiningResources.mineral(state)!=null)publishResource(w,seen);', self.settlement)
if __name__ == '__main__':
    unittest.main()
