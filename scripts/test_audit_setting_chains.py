import unittest
from audit_setting_chains import corroborates, source_chain

class ChainTest(unittest.TestCase):
    def test_only_simple_call_chains(self):
        for raw in ['this.context().path()', 'settings.setValue(context().path());']:
            self.assertEqual(source_chain(dict(name='setValue', source_expression=raw)), 'context().path()')
        for raw in ['other.context().path()', 'context(1).path()', 'settings.setOther(path());', 'flag ? a() : b()']:
            self.assertIsNone(source_chain(dict(name='setValue', source_expression=raw)))

    def test_site_api_host_order_and_constraint(self):
        row = dict(activity='A', normalized_api='api', webview_constraint=dict(types=['View']))
        methods = ['LHost;->context()LCtx;', 'LCtx;->path()Ljava/lang/String;']
        fact = dict(activity='A', api='api', site='LHost;->configure()V@10', kind='setting',
                    symbolic_this_call_chain=methods, webview=dict(type='View'))
        def check(**changes):
            return corroborates(row, dict(fact, **changes), 'context().path()', 'LHost;')
        self.assertTrue(check())
        self.assertFalse(check(activity='B'))
        self.assertFalse(check(api='other'))
        self.assertFalse(check(site='LHost2;->configure()V@10'))
        self.assertFalse(check(symbolic_this_call_chain=methods[::-1]))
        self.assertFalse(check(webview=dict(type='Other')))
