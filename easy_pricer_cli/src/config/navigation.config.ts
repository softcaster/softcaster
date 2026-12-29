import { lazy } from 'react';
import type { TreeNode } from 'primereact/treenode';

// 1. Definiamo i Lazy Components (le importazioni rimangono qui)
export const ForexView = lazy(() => import('../components/views/ForexView'));
export const FxFutureView = lazy(() => import('../components/views/FxFutureView'));
export const CmdFutureView = lazy(() => import('../components/views/CmdFutureView'));
export const HomeView = lazy(() => import('../components/views/HomeView'));
export const PlaceholderView = lazy(() => import('../components/views/PlaceholderView'));
export const BondView = lazy(() => import('../components/views/BondView.tsx'));
export const FltBondView = lazy(() => import('../components/views/FltBondView.tsx'));
export const XNoteView = lazy(() => import('../components/views/XNoteView'));
export const BondPView = lazy(() => import('../components/views/BondPView'));
export const FltBondPView = lazy(() => import('../components/views/FltBondPView'));
export const BondFutureView = lazy(() => import('../components/views/BondFutureView'));
export const BondFuturePView = lazy(() => import('../components/views/BondFuturePView.tsx'));
export const BasisTradeView = lazy(() => import('../components/views/BasisTradeView.tsx'));
export const FxFuturePView = lazy(() => import('../components/views/FxFuturePView.tsx'));
export const OptionPView = lazy(() => import('../components/views/OptionPView.tsx'));
// deal sulle opzioni: una vista per famiglia, tutte nello stesso modulo
export const FxOptionView = lazy(() => import('../components/views/OptionTradeViews.tsx').then(m => ({ default: m.FxOptionView })));
export const FxFutureOptionView = lazy(() => import('../components/views/OptionTradeViews.tsx').then(m => ({ default: m.FxFutureOptionView })));
export const BondOptionView = lazy(() => import('../components/views/OptionTradeViews.tsx').then(m => ({ default: m.BondOptionView })));
export const BondFutureOptionView = lazy(() => import('../components/views/OptionTradeViews.tsx').then(m => ({ default: m.BondFutureOptionView })));
export const IndexOptionView = lazy(() => import('../components/views/OptionTradeViews.tsx').then(m => ({ default: m.IndexOptionView })));
export const IndexFutureView = lazy(() => import('../components/views/IndexFutureView'));
export const CoveredWarrantView = lazy(() => import('../components/views/OptionTradeViews.tsx').then(m => ({ default: m.CoveredWarrantView })));
export const PositionProspectView = lazy(() => import('../components/views/PositionProspectView'));
export const AccountingProspectView = lazy(() => import('../components/views/AccountingProspectView'));

export const navigationNodes: TreeNode[] = [
  {
    key: 'master-data',
    label: 'Trades',
    //icon: 'pi pi-fw pi-building-columns',
    children: [
      {
        key: 'forex-std',
        label: 'Forex',
        //icon: 'pi pi-fw pi-briefcase',
        children: [
          {
            key: 'forex-key',
            label: 'Spot',
            //icon: 'pi pi-fw pi-money-bill',
            data: '/forex' // link
          },
          {
            key: 'fxfuture-key',
            label: 'FX Futures',
            //icon: 'pi pi-fw pi-money-bill',
            data: '/fxfuture' // link
          },
          { key: 'fxoption-key', label: 'FX Options', data: '/fxoption' },
          { key: 'fxfutureoption-key', label: 'FX Future Options', data: '/fxfutureoption' },
        ]
      },
      {
        key: 'fixed-income',
        label: 'Fixed Income',
        //icon: 'pi pi-fw pi-briefcase',
        children: [
          { key: 'bond-key', label: 'X Bonds', /*icon: 'pi pi-fw pi-building',*/ data: '/bond' },
          { key: 'fbond-key', label: 'F Bonds', /*icon: 'pi pi-fw pi-building',*/ data: '/fbond' },
          { key: 'xnote-key', label: 'X Rate notes', /*icon: 'pi pi-fw pi-building',*/ data: '/xnote' },
          { key: 'bondfuture-key', label: 'Bond Futures', /*icon: 'pi pi-fw pi-building',*/ data: '/bondfuture' },
          { key: 'bondoption-key', label: 'Bond Options', data: '/bondoption' },
          { key: 'bondfutureoption-key', label: 'Bond Future Options', data: '/bondfutureoption' }
        ]
      },
      {
        key: 'equity-index',
        label: 'Equity Index',
        children: [
          { key: 'indexfuture-key', label: 'Index Futures', data: '/indexfuture' },
          { key: 'indexoption-key', label: 'Index Options', data: '/indexoption' },
          { key: 'coveredwarrant-key', label: 'Covered Warrants', data: '/coveredwarrant' }
        ]
      },
      {
        key: 'commodity',
        label: 'Commodities',
        //icon: 'pi pi-fw pi-briefcase',
        children: [
          { key: 'cmd-key', label: 'Commodities', /*icon: 'pi pi-fw pi-building',*/ data: '/bond' },
          { key: 'cmdfuture-key', label: 'Commodities Futures', /*icon: 'pi pi-fw pi-building',*/ data: '/cmdfuture' }
        ]
      }
    ]
  },
  {
    key: 'pricing',
    label: 'Pricing',

    children: [
      {
        key: 'fixed-income-p',
        label: 'Fixed Income',
        //icon: 'pi pi-fw pi-briefcase',
        children: [
          { key: 'bond-p-key', label: 'X Bonds', /*icon: 'pi pi-fw pi-building',*/ data: '/bond-p' },
          { key: 'fbond-p-key', label: 'F Bonds', data: '/fbond-p' },
          { key: 'xnote-p-key', label: 'X Rate notes', /*icon: 'pi pi-fw pi-building',*/ data: '/xnote' },
          { key: 'bondfuture-p-key', label: 'Bond Futures', /*icon: 'pi pi-fw pi-building',*/ data: '/bondfuture-p' },
          { key: 'basistrade-p-key', label: 'Basis Trade', data: '/basis-trade' }
        ]
      },
      {
        key: 'forex-std-p',
        label: 'Forex',
        //icon: 'pi pi-fw pi-briefcase',
        children: [
          {
            key: 'forex-key-p',
            label: 'Fx Swap',
            data: '/forex-p' // link
          },
          {
            key: 'fxfuture-key-p',
            label: 'FX Futures',
            data: '/fxfuture-p' // link
          },
        ]
      },
      {
        key: 'options-p',
        label: 'Options',
        children: [
          {
            key: 'option-key-p',
            label: 'Options',   // su future, su cambio e su titolo: il modello lo sceglie la serie
            data: '/option-p'
          }
        ]
      }
    ]
  },
  {
    key: 'views',
    label: 'Holding Views',
    //icon: 'pi pi-fw pi-cog',
    children: [
      { key: 'user-key', label: 'Positions', /*icon: 'pi pi-fw pi-users',*/ data: '/position' },
      { key: 'log-key', label: 'Accounting', /*icon: 'pi pi-fw pi-list',*/ data: '/accounting' }
    ]
  },
  {
    key: 'settings',
    label: 'System Settings',
    //icon: 'pi pi-fw pi-cog',
    children: [
      { key: 'user-key', label: 'User Management', /*icon: 'pi pi-fw pi-users',*/ data: '/user' },
      { key: 'log-key', label: 'Audit Logs', /*icon: 'pi pi-fw pi-list',*/ data: '/log' }
    ]
  }
];
